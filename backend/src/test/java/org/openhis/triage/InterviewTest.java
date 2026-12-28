// Codex 辅助编写。仅用合成输入复测问询时长和并列否定。
package org.openhis.triage;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InterviewTest {
    @Test
    void preservesDecimalDurationInOneOrSeveralTurns() {
        assertThat(Interview.EMPTY.answer("咳嗽1.5天，无其他不适"))
                .isEqualTo(new Interview("咳嗽", "1.5天", "没有"));
        var intake = Interview.EMPTY.answer("干咳").answer(Interview.clean("２．５ 小时")).answer("没有");
        assertThat(intake).isEqualTo(new Interview("咳嗽", "2.5小时", "没有"));
        for (String tag : List.of("1.5天", "2.5小时", "0.5周", "0.001分钟", "999.999个月",
                "一周", "半个小时", "3天", "昨天", "今天")) {
            assertThat(InterviewDuration.extract("咳嗽" + tag)).isEqualTo(tag);
            assertThat(InterviewDuration.isValid(tag)).isTrue();
        }
    }

    @Test
    void neverUsesTheTrailingDigitsOfAnUnsupportedDuration() {
        var intake = Interview.EMPTY.answer("咳嗽");
        for (String tag : List.of("0天", "0.000天", "-1.5天", "1000.5天", "1.2345天", "1.2.5天", ".5天")) {
            assertThat(InterviewDuration.isValid(tag)).isFalse();
            assertThat(Interview.EMPTY.answer("咳嗽" + tag).duration()).isEmpty();
            assertThatThrownBy(() -> intake.answer(tag)).isInstanceOfSatisfying(TriageProblem.class,
                    error -> assertThat(error.code()).isEqualTo("MISSING_INPUT"));
        }
        assertThat(InterviewDuration.isValid("2.5小时，请改选科室")).isFalse();
    }

    @Test
    void deniedListsDoNotEndIntakeOrInventAnAnswerForOtherSymptoms() {
        for (String denial : List.of("否认胸痛和呼吸困难", "没有胸痛、抽搐以及呼吸困难",
                "无发热及胸痛", "无发热、胸痛。", "否认发热、胸痛和抽搐，", "否认胸痛与咳嗽", "不伴咳嗽或发热",
                "我确定没有胸痛", "患者说没有胸痛", "确认无呼吸困难")) {
            String text = Interview.clean("牙痛3天，" + denial);
            assertThat(Interview.urgent(text)).as(denial).isFalse();
            var intake = Interview.EMPTY.answer(text);
            assertThat(intake).isEqualTo(new Interview("牙痛", "3天", ""));
            assertThat(intake.answer("没有").ready()).isTrue();
        }
        assertThat(Interview.EMPTY.answer("否认咳嗽和发热，牙痛3天但鼻塞"))
                .isEqualTo(new Interview("牙痛", "3天", "鼻塞"));
    }

    @Test
    void separateOrUncertainUrgentMentionsStillStopIntake() {
        for (String text : List.of("没有胸痛但呼吸困难", "没有胸痛，呼吸困难", "没有胸痛和咳嗽但有抽搐",
                "没有胸痛和呼吸困难，后来胸痛", "否认胸痛和突然呼吸困难", "否认胸痛和有呼吸困难",
                "咳嗽3天，无发热、胸痛持续加重", "无发热及呼吸困难一小时", "无咳嗽、胸痛和抽搐刚刚开始",
                "否认发热和胸痛反复发作", "否认咳嗽、胸痛明显加重，伴鼻塞",
                "咳嗽3天，不能说没有胸痛和呼吸困难", "不能确定无胸痛和抽搐", "难以判断是否没有胸痛与呼吸困难",
                "不能说没有胸痛", "无法确认没有呼吸困难", "否认没有胸痛", "并非没有胸痛", "不确定没有胸痛",
                "不能否认胸痛和呼吸困难", "未否认呼吸困难", "不是没有胸痛", "抽搐，无咳嗽和胸痛")) {
            assertThat(Interview.urgent(Interview.clean(text))).as(text).isTrue();
        }
    }
}
