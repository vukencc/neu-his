// Codex 辅助编写。仅替换模型，实际走 HTTP 过滤链、会话状态机、MyBatis 和 H2 事务。
package org.openhis.triage;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openhis.triage.model.TriageModel;
import org.openhis.triage.schedule.Slot;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles("test")
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:triage_api;MODE=MySQL")
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class TriageApiTest {
    private static final String BASE = "/api/v1/triage";
    private static final String FULL = "咳嗽3天，没有其他不适";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @MockitoBean TriageModel model;

    @BeforeEach
    void prepare() {
        db.update("DELETE FROM triage_booking");
        db.update("UPDATE triage_doctor SET enabled=1");
        db.update("UPDATE triage_slot SET remaining=4, enabled=1");
        when(model.question(eq(""), eq(""), any(UUID.class))).thenReturn("主要哪里不舒服？");
        when(model.question(eq("咳嗽"), eq(""), any(UUID.class))).thenReturn("持续多久？");
        when(model.question(eq("咳嗽"), eq("3天"), any(UUID.class))).thenReturn("有其他症状吗？");
        when(model.recommend(eq("咳嗽"), eq("3天"), eq("没有"), any(UUID.class))).thenReturn(1L);
        // 较远的班次优先，使测试不受当天开诊时刻影响，并验证返回顺序来自模型。
        when(model.rank(anyString(), anyString(), anyString(), anyList(), any(UUID.class)))
                .thenAnswer(call -> rankByDate(call.getArgument(3)));
        when(model.bookingTool(anyLong(), any(UUID.class))).thenReturn("test-tool-call");
    }

    private static List<Long> rankByDate(List<Slot> candidates) {
        return candidates.stream().sorted(Comparator.comparing(Slot::date).reversed()).map(Slot::id).toList();
    }

    @Test
    void modelConversationIsStableWithinOneSessionAndPrivateAcrossSessions() throws Exception {
        var first = start();
        var second = start();
        var ids = org.mockito.ArgumentCaptor.forClass(UUID.class);
        verify(model, times(2)).question(eq(""), eq(""), ids.capture());
        var id = ids.getAllValues().get(0);
        assertThat(ids.getAllValues()).doesNotHaveDuplicates();
        var result = send(first, 0, FULL);
        verify(model).recommend(eq("咳嗽"), eq("3天"), eq("没有"), eq(id));
        assertThat(result.toString()).doesNotContain(id.toString(), first, second);
        assertThat(state(second).path("revision").asInt()).isZero();
    }

    @Test
    void startRejectsExtraFieldsAndReturnsNoSessionWhenQuestionFails() throws Exception {
        postBody(null, "/sessions", Map.of("departmentId", 1), 400);
        postBody(null, "/sessions", "[]", 400);
        verifyNoInteractions(model);
        when(model.question(eq(""), eq(""), any(UUID.class))).thenThrow(new TriageProblem(503, "MODEL_OFFLINE", "模型暂不可用"))
                .thenReturn("主要哪里不舒服？");
        var failed = postBody(null, "/sessions", Map.of(), 503);
        error(failed, "MODEL_OFFLINE");
        assertThat(failed.has("token")).isFalse();
        phase(state(start()), "ASKING", 0);
    }

    @Test
    void unavailableDepartmentCannotBeUsedToInventCandidates() throws Exception {
        var key = start();
        send(key, 0, FULL);
        error(postBody(key, "/departments/select", Map.of("revision", 1, "departmentId", 99), 400),
                "INVALID_DEPARTMENT");
        postBody(key, "/departments/select", Map.of("revision", 1, "departmentId", "1"), 400);
        db.update("UPDATE triage_doctor SET enabled=0 WHERE department_id=1");
        var empty = selectDepartment(key, 1, 1);
        phase(empty, "CHOOSING", 2);
        assertThat(empty.path("slots").size()).isZero();
        verify(model, never()).rank(anyString(), anyString(), anyString(), anyList(), any(UUID.class));
        error(postBody(key, "/slots/select", Map.of("revision", 2, "slotId", 1), 400), "INVALID_SLOT");
        assertThat(state(key)).isEqualTo(empty);
        var other = selectDepartment(key, 2, 2);
        assertThat(other.at("/slots/0/departmentId").asLong()).isEqualTo(2);
    }

    @Test
    void threeTurnsBookOnceAndDeletionOnlyEndsAccess() throws Exception {
        var key = start();
        var first = send(key, 0, "咳嗽");
        phase(first, "ASKING", 1);
        assertThat(first.path("question").asText()).isEqualTo("持续多久？");
        var second = send(key, 1, "3天");
        phase(second, "ASKING", 2);
        assertThat(second.path("question").asText()).isEqualTo("有其他症状吗？");
        var recommended = send(key, 2, "没有");
        phase(recommended, "RECOMMENDED", 3);
        assertThat(recommended.at("/recommended/id").asLong()).isOne();
        assertThat(recommended.path("department").isNull()).isTrue();
        assertThat(recommended.path("departments").size()).isEqualTo(6);
        assertThat(recommended.path("extra").asText()).isEqualTo("没有");
        var choosing = selectDepartment(key, 3, 1);
        phase(choosing, "CHOOSING", 4);
        var slots = choosing.path("slots");
        assertThat(slots.size()).isBetween(6, 9);
        assertThat(slots.get(0).path("date").asText()).isGreaterThan(slots.get(slots.size()-1).path("date").asText());
        var selected = slots.get(0);
        long id = selected.path("id").asLong();
        int before = remaining(id);
        var pending = selectFirst(key, choosing);
        phase(pending, "PENDING", 5);
        assertThat(pending.path("selected")).isEqualTo(selected);
        assertThat(pending.path("confirmationId").asText()).isNotBlank();
        assertThat(pending.path("receipt").isNull()).isTrue();
        assertThat(remaining(id)).isEqualTo(before);
        assertThat(bookings()).isZero();
        verify(model, never()).bookingTool(anyLong(), any(UUID.class));

        var booked = confirm(key, pending, 200);
        phase(booked, "BOOKED", 6);
        var receipt = booked.path("receipt");
        assertThat(receipt.path("number").asText()).startsWith("GH-");
        assertThat(receipt.path("slotId").asLong()).isEqualTo(id);
        assertThat(receipt.path("departmentName").asText()).isEqualTo("内科");
        for (var field : List.of("doctorName", "date", "period", "fee")) {
            assertThat(receipt.path(field)).isEqualTo(selected.path(field));
        }
        assertThat(confirm(key, pending, 200)).isEqualTo(booked);
        assertThat(state(key)).isEqualTo(booked);
        verify(model, times(1)).bookingTool(eq(id), any(UUID.class));
        perform(key, delete(BASE + "/sessions/current"), 204);
        error(perform(key, get(BASE + "/state"), 401), "SESSION_EXPIRED");
        assertThat(bookings()).isOne();
        assertThat(remaining(id)).isEqualTo(before - 1);
        assertThat(db.queryForObject("SELECT receipt_no FROM triage_booking", String.class))
                .isEqualTo(receipt.path("number").asText());
    }

    @Test
    void requiresBearerOnEveryPrivateRoute() throws Exception {
        perform(null, get(BASE + "/state"), 401);
        perform(null, delete(BASE + "/sessions/current"), 401);
        postBody(null, "/messages", Map.of("revision", 0, "text", FULL), 401);
        postBody(null, "/departments/select", Map.of("revision", 1, "departmentId", 1), 401);
        postBody(null, "/slots/select", Map.of("revision", 2, "slotId", 1), 401);
        postBody(null, "/confirm", Map.of("revision", 3, "confirmed", true,
                "confirmationId", UUID.randomUUID().toString()), 401);
        perform("invalid", get(BASE + "/state"), 401);
        verifyNoInteractions(model);
    }

    @Test
    void rejectsOtherSessionsConfirmationAndInvalidatesOldSelection() throws Exception {
        var a = start();
        var b = start();
        var pendingA = reachPending(a);
        var pendingB = reachPending(b);
        assertThat(pendingA.path("confirmationId")).isNotEqualTo(pendingB.path("confirmationId"));
        error(confirm(b, pendingA, 409), "BAD_CONFIRMATION");
        assertThat(state(b)).isEqualTo(pendingB);
        var reselected = selectFirst(a, pendingA);
        assertThat(reselected.path("confirmationId")).isNotEqualTo(pendingA.path("confirmationId"));
        error(confirm(a, pendingA, 409), "BAD_CONFIRMATION");
        var changed = selectDepartment(a, reselected.path("revision").asInt(), 2);
        assertThat(changed.at("/recommended/id").asInt()).isOne();
        assertThat(changed.at("/department/id").asInt()).isEqualTo(2);
        assertThat(changed.path("confirmationId").isNull()).isTrue();
        assertThat(changed.path("selected").isNull()).isTrue();
        error(confirm(a, reselected, 409), "BAD_CONFIRMATION");
        verify(model, never()).bookingTool(anyLong(), any(UUID.class));
        assertThat(bookings()).isZero();
        phase(confirm(b, pendingB, 200), "BOOKED", 4);
        assertThat(state(a)).isEqualTo(changed);
    }

    @Test
    void malformedInputDoesNotAdvanceOrCallTheModel() throws Exception {
        var key = start();
        var original = state(key);
        for (var invalid : List.of(
                "{}", "{\"revision\":\"0\",\"text\":\"咳嗽\"}", "{\"revision\":0.5,\"text\":\"咳嗽\"}",
                "{\"revision\":-1,\"text\":\"咳嗽\"}", "{\"revision\":4294967296,\"text\":\"咳嗽\"}",
                "{\"revision\":0,\"text\":true}", "{\"revision\":0,\"text\":\"\"}",
                "{\"revision\":0,\"text\":\"咳嗽\",\"fee\":0}", "{\"revision\":1,\"revision\":0,\"text\":\"咳嗽\"}",
                "{\"revision\":0,\"text\":\"咳嗽\",\"text\":\"皮疹\"}", "{\"revision\":0,\"text\":\"咳嗽\"}{}")) {
            postBody(key, "/messages", invalid, 400);
        }
        postBody(key, "/messages", Map.of("revision", 0, "text", "咳嗽" + "啊".repeat(199)), 400);
        error(postBody(key, "/messages", Map.of("revision", 1, "text", FULL), 409), "STALE_REVISION");
        error(postBody(key, "/departments/select", Map.of("revision", 0, "departmentId", 1), 409), "INVALID_PHASE");
        assertThat(state(key)).isEqualTo(original);
        verify(model, only()).question(eq(""), eq(""), any(UUID.class));
        phase(send(key, 0, "咳嗽" + "啊".repeat(198)), "ASKING", 1);
    }

    @Test
    void denialOfOneSymptomDoesNotEndTheInterviewOrAnswerForAllOthers() throws Exception {
        for (var denial : List.of("没有胸痛", "无胸口疼", "否认呼吸困难", "不伴有胸痛", "未出现抽搐",
                "没有胸痛，也没有呼吸困难", "否认胸痛和呼吸困难", "无发热、胸痛。")) {
            var key = start();
            var next = send(key, 0, "咳嗽3天，" + denial);
            phase(next, "ASKING", 1);
            assertThat(next.path("extra").asText()).isEmpty();
            phase(send(key, 1, "没有"), "RECOMMENDED", 2);
        }
    }

    @Test
    void deniedSymptomsAreNotSentAsTheChiefComplaintOrAnAccompanyingSymptom() throws Exception {
        when(model.question(eq("牙痛"), eq("3天"), any(UUID.class))).thenReturn("有其他症状吗？");
        when(model.recommend(eq("牙痛"), eq("3天"), eq("没有"), any(UUID.class))).thenReturn(6L);
        for (var text : List.of("否认咳嗽，牙痛3天", "未出现发烧，牙疼3天", "牙痛3天，否认有咳嗽",
                "不咳嗽，牙痛3天", "没有咳嗽，牙痛3天，不伴有发热")) {
            var key = start();
            var next = send(key, 0, text);
            phase(next, "ASKING", 1);
            assertThat(next.path("symptom").asText()).isEqualTo("牙痛");
            assertThat(next.path("extra").asText()).isEmpty();
            assertThat(send(key, 1, "没有").at("/recommended/id").asLong()).isEqualTo(6);
        }
        verify(model, times(5)).recommend(eq("牙痛"), eq("3天"), eq("没有"), any(UUID.class));
        verify(model, never()).recommend(eq("咳嗽"), anyString(), anyString(), any(UUID.class));
        var key = start();
        error(postBody(key, "/messages", Map.of("revision", 0, "text", "否认咳嗽"), 400), "UNKNOWN_SYMPTOM");
        phase(state(key), "ASKING", 0);
    }

    @Test
    void negationCannotHideAnotherUrgentMention() throws Exception {
        for (var text : List.of("没有胸痛但呼吸困难", "胸痛，无抽搐", "昨天没有胸痛，今天胸痛",
                "不是没有胸痛", "不能否认胸痛", "咳嗽3天，无发热、胸痛持续加重",
                "牙痛3天，否认抽搐和呼吸困难已持续2小时", "咳嗽3天，不能说没有胸痛和呼吸困难",
                "咳嗽3天，无法确定没有胸痛和抽搐")) {
            var key = start();
            phase(send(key, 0, text), "URGENT", 1);
            error(postBody(key, "/departments/select", Map.of("revision", 1, "departmentId", 1), 409),
                    "INVALID_PHASE");
        }
        verify(model, never()).recommend(anyString(), anyString(), anyString(), any(UUID.class));
        assertThat(bookings()).isZero();
    }

    @Test
    void privateTextNeverEntersModelAndUrgentStopsBooking() throws Exception {
        var key = start();
        error(postBody(key, "/messages", Map.of("revision", 0, "text", "我叫模拟甲，咳嗽3天"), 400), "PRIVATE_INPUT");
        var initial = state(key);
        phase(initial, "ASKING", 0);
        assertThat(initial.path("symptom").asText()).isEmpty();
        var stopped = send(key, 0, "呼吸困难");
        phase(stopped, "URGENT", 1);
        assertThat(stopped.path("slots").size()).isZero();
        error(postBody(key, "/messages", Map.of("revision", 1, "text", FULL), 409), "INVALID_PHASE");
        error(postBody(key, "/departments/select", Map.of("revision", 1, "departmentId", 1), 409), "INVALID_PHASE");
        verify(model, only()).question(eq(""), eq(""), any(UUID.class));
        assertThat(bookings()).isZero();
    }

    @Test
    void rejectsUnconfirmedOrModifiedRequestBeforeInvokingTool() throws Exception {
        var key = start();
        var pending = reachPending(key);
        var id = pending.path("confirmationId").asText();
        for (var value : List.of("true", 1, "yes")) {
            postBody(key, "/confirm", Map.of("revision", 3, "confirmationId", id, "confirmed", value), 400);
        }
        postBody(key, "/confirm", Map.of("revision", 3, "confirmationId", id, "confirmed", true, "slotId", 1), 400);
        postBody(key, "/confirm", Map.of("revision", 3, "confirmationId", id, "confirmed", false), 409);
        error(postBody(key, "/confirm", Map.of("revision", 2, "confirmationId", id, "confirmed", true), 409),
                "STALE_REVISION");
        assertThat(state(key)).isEqualTo(pending);
        assertThat(bookings()).isZero();
        verify(model, never()).bookingTool(anyLong(), any(UUID.class));
    }

    @Test
    void failedInferenceCanBeRetriedWithoutConsumingTheVersionOrSlot() throws Exception {
        var key = start();
        when(model.recommend(eq("咳嗽"), eq("3天"), eq("没有"), any(UUID.class)))
                .thenThrow(new TriageProblem(503, "MODEL_OFFLINE", "模型离线")).thenReturn(1L);
        error(postBody(key, "/messages", Map.of("revision", 0, "text", FULL), 503), "MODEL_OFFLINE");
        phase(state(key), "ASKING", 0);
        phase(send(key, 0, FULL), "RECOMMENDED", 1);
        when(model.rank(anyString(), anyString(), anyString(), anyList(), any(UUID.class))).thenReturn(List.of(-1L))
                .thenAnswer(call -> rankByDate(call.getArgument(3)));
        error(postBody(key, "/departments/select", Map.of("revision", 1, "departmentId", 1), 502), "MODEL_INVALID");
        phase(state(key), "RECOMMENDED", 1);
        var pending = selectFirst(key, selectDepartment(key, 1, 1));
        long id = pending.at("/selected/id").asLong();
        int before = remaining(id);
        when(model.bookingTool(eq(id), any(UUID.class))).thenThrow(new TriageProblem(504, "MODEL_TIMEOUT", "超时"))
                .thenReturn("", "test-call");
        error(confirm(key, pending, 504), "MODEL_TIMEOUT");
        error(confirm(key, pending, 502), "MODEL_INVALID");
        assertThat(state(key)).isEqualTo(pending);
        assertThat(bookings()).isZero();
        assertThat(remaining(id)).isEqualTo(before);
        phase(confirm(key, pending, 200), "BOOKED", 4);
        assertThat(bookings()).isOne();
        assertThat(remaining(id)).isEqualTo(before - 1);
    }

    @Test
    void changedDepartmentNameRequiresANewConfirmation() throws Exception {
        var key = start();
        var pending = reachPending(key);
        var slot = pending.at("/selected/id").asLong();
        int before = remaining(slot);
        db.update("UPDATE department SET dept_name='模拟改名' WHERE id=1");
        try {
            error(confirm(key, pending, 409), "SLOT_UNAVAILABLE");
            assertThat(remaining(slot)).isEqualTo(before);
            assertThat(state(key).path("receipt").isNull()).isTrue();
        } finally {
            db.update("UPDATE department SET dept_name='内科' WHERE id=1");
        }
    }

    @Test
    void rechecksSlotOnSelectionAndOnConfirmationAndClearsStaleChoices() throws Exception {
        var key = start();
        send(key, 0, FULL);
        var choices = selectDepartment(key, 1, 1);
        long first = choices.at("/slots/0/id").asLong();
        db.update("UPDATE triage_slot SET enabled=0 WHERE id=?", first);
        error(postBody(key, "/slots/select", Map.of("revision", 2, "slotId", first), 409), "SLOT_UNAVAILABLE");
        var invalidated = state(key);
        phase(invalidated, "CHOOSING", 3);
        assertThat(invalidated.path("slots").size()).isZero();
        var fresh = selectDepartment(key, 3, 1);
        error(postBody(key, "/slots/select", Map.of("revision", 4, "slotId", first), 400), "INVALID_SLOT");
        var pending = selectFirst(key, fresh);
        long second = pending.at("/selected/id").asLong();
        db.update("UPDATE triage_slot SET remaining=0 WHERE id=?", second);
        error(confirm(key, pending, 409), "SLOT_UNAVAILABLE");
        var reset = state(key);
        phase(reset, "CHOOSING", 6);
        assertThat(reset.path("confirmationId").isNull()).isTrue();
        assertThat(reset.path("selected").isNull()).isTrue();
        assertThat(bookings()).isZero();
        assertThat(remaining(second)).isZero();
        phase(confirm(key, selectFirst(key, selectDepartment(key, 6, 1)), 200), "BOOKED", 9);
    }

    private String start() throws Exception {
        var session = postBody(null, "/sessions", Map.of(), 200);
        phase(session.path("state"), "ASKING", 0);
        assertThat(session.at("/state/question").asText()).isEqualTo("主要哪里不舒服？");
        return session.path("token").asText();
    }

    private JsonNode state(String key) throws Exception {
        return perform(key, get(BASE + "/state"), 200);
    }

    private JsonNode send(String key, int revision, String text) throws Exception {
        return postBody(key, "/messages", Map.of("revision", revision, "text", text), 200);
    }

    private JsonNode selectDepartment(String key, int revision, long id) throws Exception {
        return postBody(key, "/departments/select", Map.of("revision", revision, "departmentId", id), 200);
    }

    private JsonNode selectFirst(String key, JsonNode state) throws Exception {
        return postBody(key, "/slots/select", Map.of("revision", state.path("revision").asInt(),
                "slotId", state.at("/slots/0/id").asLong()), 200);
    }

    private JsonNode reachPending(String key) throws Exception {
        send(key, 0, FULL);
        return selectFirst(key, selectDepartment(key, 1, 1));
    }

    private JsonNode confirm(String key, JsonNode pending, int status) throws Exception {
        return postBody(key, "/confirm", Map.of("revision", pending.path("revision").asInt(),
                "confirmationId", pending.path("confirmationId").asText(), "confirmed", true), status);
    }

    private JsonNode postBody(String key, String path, Object body, int expected) throws Exception {
        String text = body instanceof String raw ? raw : json.writeValueAsString(body);
        return perform(key, post(BASE + path).contentType(MediaType.APPLICATION_JSON).content(text), expected);
    }

    private JsonNode perform(String key, MockHttpServletRequestBuilder request, int expected) throws Exception {
        if (key != null) request.header("Authorization", "Bearer " + key);
        var response = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse();
        if (expected == 204) {
            assertThat(response.getContentAsByteArray()).isEmpty();
            return null;
        }
        var result = json.readTree(response.getContentAsString(StandardCharsets.UTF_8));
        if (expected >= 400) {
            assertThat(result.size()).isEqualTo(2);
            assertThat(result.path("code").asText()).isNotBlank();
            assertThat(result.path("message").asText()).isNotBlank();
        }
        return result;
    }

    private static void phase(JsonNode state, String phase, int revision) {
        assertThat(state.path("phase").asText()).isEqualTo(phase);
        assertThat(state.path("revision").asInt(-1)).isEqualTo(revision);
        assertThat(state.has("token")).isFalse();
    }

    private static void error(JsonNode response, String code) {
        assertThat(response.path("code").asText()).isEqualTo(code);
    }

    private int bookings() {
        return db.queryForObject("SELECT COUNT(*) FROM triage_booking", Integer.class);
    }

    private int remaining(long id) {
        return db.queryForObject("SELECT remaining FROM triage_slot WHERE id=?", Integer.class, id);
    }
}
