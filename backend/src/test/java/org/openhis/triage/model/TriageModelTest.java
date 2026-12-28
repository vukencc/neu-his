// Codex 辅助编写。回环 HTTP 替身验证实际序列化边界及异常路径，不需模型权重。
package org.openhis.triage.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.openhis.triage.TriageProblem;
import org.openhis.triage.schedule.Slot;

class TriageModelTest {
    private final UUID conversation = UUID.randomUUID();
    private final ObjectMapper json = new ObjectMapper();
    private HttpServer server;
    private TriageModel model;
    private volatile JsonNode request;
    private volatile String body = "";
    private volatile String authorization;
    private volatile String nextBody;
    private volatile int delayMs;
    private volatile int status = 200;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            try (exchange) {
                request = json.readTree(exchange.getRequestBody());
                authorization = exchange.getRequestHeaders().getFirst("Authorization");
                var bytes = body.getBytes(StandardCharsets.UTF_8);
                if (nextBody != null) {
                    body = nextBody;
                    nextBody = null;
                }
                exchange.sendResponseHeaders(status, bytes.length);
                if (delayMs > 0) Thread.sleep(delayMs);
                exchange.getResponseBody().write(bytes);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        server.start();
        model = new TriageModel(json, new ModelSettings("local", "", "", "", server.getAddress().getPort(), 2000));
    }

    @AfterEach
    void stop() {
        if (server != null) server.stop(0);
    }

    @Test
    void sendsConfiguredNameAndBearerOnlyAsAHeader() {
        var base = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/";
        var settings = new ModelSettings("local", base, "synthetic-value", "demo/model", 1, 2000);
        var custom = new TriageModel(json, settings);
        body = answer("question", "还有其他伴随症状吗？");
        custom.question("咳嗽", "2.5小时", conversation);
        assertThat(request.path("model").textValue()).isEqualTo("demo/model");
        assertThat(request.toString()).contains("2.5小时").doesNotContain("synthetic-value");
        assertThat(authorization).isEqualTo("Bearer synthetic-value");
        model.question("咳嗽", "1.5天", conversation);
        assertThat(authorization).isNull();
        assertThat(request.toString()).contains("1.5天");
    }

    @Test
    void rechecksConflictsAndRejectsAnotherMismatch() {
        body = answer("department", "外科");
        nextBody = answer("department", "内科");
        assertThat(model.recommend("咳嗽", "3天", "鼻塞", conversation)).isEqualTo(1);
        assertThat(request.at("/response_format/json_schema/schema/properties/department/enum"))
                .isEqualTo(json.valueToTree(List.of("内科")));
        body = answer("department", "外科");
        problem(502, "MODEL_INVALID", () -> model.recommend("咳嗽", "3天", "鼻塞", conversation));
        body = answer("specialty", "呼吸与咳嗽 2");
        var slots = List.of(slot(2, "呼吸与咳嗽", 2), slot(3, "消化与腹痛", 1));
        assertThat(model.rank("腹痛", "3天", "没有", slots, conversation)).containsExactly(3L, 2L);
        assertThat(model.rank("鼻塞", "3天", "没有", slots, conversation)).containsExactly(2L, 3L);
    }

    @Test
    void openCodeStopStillRequiresASingleNativeCallWithExactArguments() {
        var cloud = new TriageModel(json, new ModelSettings("cloud", "https://opencode.ai/inference/go/openai/v1",
                "synthetic-value", "demo", 18089, null));
        var fn = Map.of("id", "sample", "type", "function", "function", Map.of("name", "book_appointment",
                "arguments", "{\"slotId\":42}"));
        var valid = Map.of("finish_reason", "stop", "message", Map.of("role", "assistant", "tool_calls", List.of(fn)));
        assertThat(cloud.checkedBooking(json.valueToTree(valid), 42)).isEqualTo("sample");
        problem(502, "MODEL_INVALID", () -> cloud.checkedBooking(json.valueToTree(valid), 43));
        problem(502, "MODEL_INVALID", () -> model.checkedBooking(json.valueToTree(valid), 42));
        for (var message : List.of(Map.of("content", "挂号成功"), Map.of("tool_calls", List.of(fn, fn)),
                Map.of("tool_calls", List.of(fn), "content", "附带文本"))) {
            var bad = json.valueToTree(Map.of("finish_reason", "stop", "message", message));
            problem(502, "MODEL_INVALID", () -> cloud.checkedBooking(bad, 42));
        }
    }

    @Test
    void restrictsQuestionToCurrentStage() {
        body = answer("question", "这种不适持续多久了？");
        assertThat(model.question("咳嗽", "", conversation)).isEqualTo("这种不适持续多久了？");
        assertThat(request.at("/response_format/json_schema/strict").booleanValue()).isTrue();
        problem(502, "MODEL_INVALID", () -> model.question("咳嗽", "3天", conversation));
        body = answer("question", "自由文本不能直接显示");
        problem(502, "MODEL_INVALID", () -> model.question("", "", conversation));
    }

    @Test
    void usesOnlyStructuredSymptomsAndModelSelectedDepartment() {
        body = answer("department", "眼科");
        assertThat(model.recommend("眼睛痒", "半个月", "伴发热", conversation)).isEqualTo(5);
        assertThat(request.at("/messages/1/content").textValue()).contains("眼睛痒", "半个月", "发热");
        model.recommend("眼睛痒", "模拟证件0000", "未脱敏的其他文本", conversation);
        assertThat(request.toString()).doesNotContain("模拟证件", "0000", "未脱敏");
        request = null;
        problem(400, "UNKNOWN_SYMPTOM", () -> model.recommend("测试姓名和未知文字", "1天", "", conversation));
        assertThat(request).isNull();
    }

    @Test
    void rejectsUnsupportedDepartmentAndMalformedResponses() {
        for (var unexpected : List.of(answer("department", "未知科室"), "{}", "[]", "not json",
                answer("department", "内科") + "{}", "{\"choices\":[],\"choices\":[]}")) {
            body = unexpected;
            problem(502, "MODEL_INVALID", () -> model.recommend("咳嗽", "3天", "没有", conversation));
        }
    }

    @Test
    void ordersByReturnedGroupOnlyAndRejectsInventedOrUnavailableSlots() {
        var slots = List.of(slot(3, "呼吸与咳嗽", 2), slot(6, "消化与腹痛", 1), slot(7, "消化与腹痛", 0),
                slot(6, "消化与腹痛", 1), slot(9, "消化与腹痛", 5));
        body = answer("specialty", "消化与腹痛 6,9");
        assertThat(model.rank("腹痛", "3天", "没有", slots, conversation)).containsExactly(6L, 9L, 3L);
        assertThat(request.toString()).contains("呼吸与咳嗽 3", "消化与腹痛 6,9").doesNotContain("演示姓名");
        for (var wrong : List.of("消化与腹痛 6,7,9", "消化与腹痛 6,9,99", "消化与腹痛 9,6")) {
            body = answer("specialty", wrong);
            problem(502, "MODEL_INVALID", () -> model.rank("腹痛", "3天", "没有", slots, conversation));
        }
        request = null;
        assertThat(model.rank("咳嗽", "3天", "", List.of(slot(4, "呼吸与咳嗽", 0)), conversation)).isEmpty();
        assertThat(request).isNull();
    }

    @Test
    void requiresNamedToolWithTheConfirmedNumericId() {
        body = tool("book_appointment", "{\"slotId\":42}");
        assertThat(model.bookingTool(42, conversation)).isEqualTo("test-call");
        assertThat(request.at("/tools/0/type").textValue()).isEqualTo("function");
        assertThat(request.at("/tools/0/function/name").textValue()).isEqualTo("book_appointment");
        assertThat(request.at("/tools/0/function/parameters/properties/slotId/enum/0").longValue()).isEqualTo(42);
        assertThat(request.at("/tool_choice/type").textValue()).isEqualTo("function");
        assertThat(request.at("/tool_choice/function/name").textValue()).isEqualTo("book_appointment");
        assertThat(request.has("response_format")).isFalse();
        problem(400, "INVALID_SLOT", () -> model.bookingTool(0, conversation));
    }

    @Test
    void rejectsUnconfirmedIdExtraArgumentsDuplicateKeysAndNonIntegers() {
        for (var args : List.of("{\"slotId\":41}", "{\"slotId\":42,\"other\":true}", "{\"slotId\":\"42\"}",
                "{\"slotId\":42.0}", "{\"slotId\":41,\"slotId\":42}", "{\"slotId\":42}{}",
                "{\"slotId\":18446744073709551658}", "{}", "42", "not json")) {
            body = tool("book_appointment", args);
            problem(502, "MODEL_INVALID", () -> model.bookingTool(42, conversation));
        }
    }

    @Test
    void rejectsTextImitatingCallsWrongNameMissingIdAndRepeatedCalls() {
        var args = "{\"slotId\":42}";
        var valid = tool("book_appointment", args);
        var call = json.valueToTree(Map.of("id", "test-call", "type", "function",
                "function", Map.of("name", "book_appointment", "arguments", args)));
        for (var invalid : List.of(answer("book_appointment", args), tool("other", args),
                valid.replace("test-call", ""), result("stop", Map.of("role", "assistant", "tool_calls", List.of(call))),
                result("stop", Map.of("role", "assistant", "content", call.toString())),
                result("tool_calls", Map.of("role", "assistant", "tool_calls", List.of(call, call))),
                result("tool_calls", Map.of("role", "assistant", "content", "附带输出", "tool_calls", List.of(call))))) {
            body = invalid;
            problem(502, "MODEL_INVALID", () -> model.bookingTool(42, conversation));
        }
    }

    @Test
    void unavailableServerAndHttpFailureDoNotBecomeBookings() {
        status = 503;
        body = "unavailable";
        problem(503, "MODEL_OFFLINE", () -> model.bookingTool(42, conversation));
        server.stop(0);
        server = null;
        problem(503, "MODEL_OFFLINE", () -> model.bookingTool(42, conversation));
    }

    @Test
    void enforcesTimeoutEvenAfterHttpHeaders() {
        delayMs = 800;
        body = tool("book_appointment", "{\"slotId\":42}");
        var slow = new TriageModel(json, new ModelSettings("local", "", "", "", server.getAddress().getPort(), 150));
        problem(504, "MODEL_TIMEOUT", () -> slow.bookingTool(42, conversation));
    }

    private Slot slot(long id, String specialty, int remaining) {
        return new Slot(id, 1, "演示姓名", "主治医师", specialty, LocalDate.now(), "上午", remaining, BigDecimal.TEN);
    }

    private String answer(String key, String value) {
        return result("stop", Map.of("role", "assistant", "content", json.valueToTree(Map.of(key, value)).toString()));
    }

    private String tool(String name, String args) {
        var call = Map.of("id", "test-call", "type", "function", "function", Map.of("name", name, "arguments", args));
        return result("tool_calls", Map.of("role", "assistant", "tool_calls", List.of(call)));
    }

    private String result(String reason, Map<String, ?> message) {
        return json.valueToTree(Map.of("choices", List.of(Map.of("finish_reason", reason, "message", message)))).toString();
    }

    private void problem(int status, String code, Executable call) {
        var thrown = assertThrows(TriageProblem.class, call);
        assertThat(thrown.status()).isEqualTo(status);
        assertThat(thrown.code()).isEqualTo(code);
    }
}
