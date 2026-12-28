// Codex 辅助实现。仅用于核对课程的虚构主诉、科室和教学专长。
package org.openhis.triage.model;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

final class TeachingCatalog {
    private record Scope(String department, List<String> symptoms) {}

    private static final List<Scope> SCOPES = List.of(
            new Scope("内科", List.of("咳嗽", "发热", "头痛", "腹痛")),
            new Scope("皮肤科", List.of("皮疹", "皮肤瘙痒")),
            new Scope("耳鼻喉科", List.of("耳痛", "鼻塞", "咽痛")),
            new Scope("眼科", List.of("眼睛痒", "眼痛")),
            new Scope("口腔科", List.of("牙痛", "牙龈肿痛")),
            new Scope("外科", List.of("扭伤", "关节痛")));

    private static final Set<String> SYMPTOMS = SCOPES.stream()
            .flatMap(scope -> scope.symptoms().stream()).collect(Collectors.toUnmodifiableSet());
    private static final String GUIDE = SCOPES.stream()
            .map(scope -> scope.department() + "：" + String.join("、", scope.symptoms()))
            .collect(Collectors.joining("；", "你是模拟挂号分诊助手。仅根据主诉选择匹配的科室名称。", "。"));

    // data.sql 中没有直接使用主诉字样的四种教学专长。
    private static final Map<String, String> SPECIALTIES = Map.of(
            "皮肤瘙痒", "湿疹与瘙痒", "咽痛", "咽喉与声音",
            "耳痛", "耳鸣与听力", "牙龈肿痛", "牙周与牙龈");

    private TeachingCatalog() {}

    static Set<String> symptoms() { return SYMPTOMS; }

    static String guide() { return GUIDE; }

    // 仅在模型返回有效候选后比对，不能用于恢复失败或越界的推理。
    static String department(String symptom, String selected) {
        for (var scope : SCOPES) {
            if (scope.symptoms().contains(symptom)) return scope.department();
        }
        return selected;
    }

    static List<Long> preferred(String symptom, Map<String, List<Long>> groups, List<Long> selected) {
        // 仅比较本次实际可约的专长组。多组吻合时保留模型已选的匹配组。
        List<Long> first = null;
        for (var group : groups.entrySet()) {
            var name = group.getKey();
            var ids = group.getValue();
            if (ids.isEmpty()) continue;
            if (name.equals(SPECIALTIES.get(symptom)) || List.of(name.split("[与、]")).contains(symptom)) {
                if (ids.equals(selected)) return selected;
                if (first == null) first = ids;
            }
        }
        return first == null ? selected : first;
    }
}
