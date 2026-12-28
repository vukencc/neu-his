// Codex 辅助编写。用本轮教学数据核对主诉、候选专长和动态排班。
package org.openhis.triage.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TeachingCatalogTest {
    @Test
    void tiesPromptAndValidationToTheSameFifteenChiefComplaints() {
        var scopes = Map.of("内科", "咳嗽、发热、头痛、腹痛", "外科", "扭伤、关节痛",
                "皮肤科", "皮疹、皮肤瘙痒", "耳鼻喉科", "耳痛、鼻塞、咽痛",
                "眼科", "眼睛痒、眼痛", "口腔科", "牙痛、牙龈肿痛");
        assertThat(TeachingCatalog.symptoms()).hasSize(15);
        scopes.forEach((dept, complaints) -> {
            assertThat(TeachingCatalog.guide()).contains(dept + "：" + complaints);
            for (var symptom : complaints.split("、")) {
                assertThat(TeachingCatalog.symptoms()).contains(symptom);
                var conflicting = dept.equals("外科") ? "内科" : "外科";
                assertThat(TeachingCatalog.department(symptom, conflicting)).isEqualTo(dept);
                assertThat(TeachingCatalog.department(symptom, dept)).isEqualTo(dept);
            }
        });
    }

    @Test
    void usesTheEntireMatchingGroupFromThisQueryIncludingChangedDateAndIdOrder() {
        var groups = new LinkedHashMap<String, List<Long>>();
        groups.put("呼吸与咳嗽", List.of(1L, 19L));
        groups.put("消化与腹痛", List.of(20L, 2L));
        groups.put("心血管与血压", List.of(3L, 21L));
        var selected = groups.get("呼吸与咳嗽");
        assertThat(TeachingCatalog.preferred("腹痛", groups, selected)).containsExactly(20L, 2L);
        groups.put("消化与腹痛", List.of(38L));
        assertThat(TeachingCatalog.preferred("腹痛", groups, selected)).containsExactly(38L);
        groups.remove("消化与腹痛");
        assertThat(TeachingCatalog.preferred("腹痛", groups, selected)).isEqualTo(selected);
        assertThat(TeachingCatalog.preferred("发热", groups, selected)).isEqualTo(selected);
    }

    @Test
    void respectsKnownSpecialtiesAndKeepsModelPreferenceAmongMultipleMatches() {
        var groups = new LinkedHashMap<String, List<Long>>();
        groups.put("鼻炎与鼻塞", List.of(10L));
        groups.put("耳鸣与听力", List.of(12L));
        groups.put("咽喉与声音", List.of(11L));
        assertThat(TeachingCatalog.preferred("鼻塞", groups, List.of(12L))).containsExactly(10L);
        assertThat(TeachingCatalog.preferred("耳痛", groups, List.of(10L))).containsExactly(12L);
        assertThat(TeachingCatalog.preferred("咽痛", groups, List.of(10L))).containsExactly(11L);
        groups.put("鼻塞与咽喉", List.of(56L));
        assertThat(TeachingCatalog.preferred("鼻塞", groups, List.of(56L))).containsExactly(56L);
        assertThat(TeachingCatalog.preferred("牙痛", groups, List.of(11L))).containsExactly(11L);
    }
}
