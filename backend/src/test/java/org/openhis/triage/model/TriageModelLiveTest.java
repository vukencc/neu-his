// Codex 辅助编写。需自行启动固定版本的本机模型，默认跳过，绝不使用云端接口。
package org.openhis.triage.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.openhis.triage.schedule.Slot;

@EnabledIfEnvironmentVariable(named = "HIS_AI_LIVE", matches = "true")
class TriageModelLiveTest {
    private final UUID conversation = UUID.randomUUID();
    private final TriageModel model = new TriageModel(new ObjectMapper(), new ModelSettings("local", "", "", "",
            Integer.parseInt(System.getenv().getOrDefault("HIS_AI_PORT", "18089")), 10000));

    @Test
    void choosesQuestionFromEachStage() {
        assertThat(model.question("", "", conversation)).containsAnyOf("哪里不舒服", "症状是什么");
        assertThat(model.question("咳嗽", "", conversation)).containsAnyOf("多久", "多长时间");
        assertThat(model.question("咳嗽", "3天", conversation)).containsAnyOf("伴随症状", "其他不舒服");
    }

    @Test
    void recommendsAllSixDemoDepartments() {
        var examples = List.of("咳嗽", "扭伤", "皮疹", "耳痛", "眼睛痒", "牙痛");
        for (int i = 0; i < examples.size(); i++) {
            assertThat(model.recommend(examples.get(i), "3天", "没有", conversation)).as(examples.get(i)).isEqualTo(i + 1L);
        }
    }

    @Test
    void selectsSpecialtyFromNineActualCandidatesAndIssuesBookingCall() {
        var specialties = List.of("呼吸与咳嗽", "消化与腹痛", "心血管与血压");
        var slots = new ArrayList<Slot>();
        for (int day = 0; day < 3; day++) {
            for (int i = 0; i < specialties.size(); i++) {
                slots.add(new Slot(1 + day * 18L + i, 1, "模拟医生", "主治医师", specialties.get(i),
                        LocalDate.now().plusDays(day), "上午", 3, BigDecimal.TEN));
            }
        }
        var cough = model.rank("咳嗽", "3天", "没有", slots, conversation);
        var abdomen = model.rank("腹痛", "3天", "没有", slots, conversation);
        assertThat(cough).hasSize(9).doesNotHaveDuplicates().startsWith(1L, 19L, 37L);
        assertThat(abdomen).hasSize(9).doesNotHaveDuplicates().startsWith(2L, 20L, 38L);
        assertThat(model.bookingTool(cough.get(0), conversation)).isNotBlank();
        assertThat(model.bookingTool(38, conversation)).isNotBlank();
    }
}
