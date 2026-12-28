// Codex 辅助实现。只从合成输入中保留受支持的症状和时长标签，不把自由文本送给模型。
package org.openhis.triage;

import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.regex.Pattern;
import static java.util.Map.entry;

record Interview(String symptom, String duration, String extra) {
    static final Interview EMPTY = new Interview("","","");
    private static final Pattern URGENT = Pattern.compile(
            "胸痛|胸口[疼痛]|呼吸困难|喘不上气|昏迷|抽搐|意识丧失|失去意识|大出血");
    private static final Pattern PRIVATE = Pattern.compile("@|(?:[0-9][ -]*){7}|身份证|手机号|我叫|姓名|住址|电话");
    private static final Map<String,String> ALIASES = Map.ofEntries(
            entry("咳嗽","咳嗽"),entry("干咳","咳嗽"),entry("咳痰","咳嗽"),entry("发烧","发热"),
            entry("发热","发热"),entry("头痛","头痛"),entry("头疼","头痛"),entry("腹痛","腹痛"),
            entry("肚子疼","腹痛"),entry("肚子痛","腹痛"),entry("喉咙痛","咽痛"),entry("嗓子疼","咽痛"),
            entry("喉咙疼","咽痛"),entry("咽痛","咽痛"),entry("耳痛","耳痛"),entry("耳朵疼","耳痛"),
            entry("鼻塞","鼻塞"),entry("皮疹","皮疹"),entry("红疹","皮疹"),entry("疹子","皮疹"),
            entry("皮肤痒","皮肤瘙痒"),entry("皮肤瘙痒","皮肤瘙痒"),entry("眼睛痒","眼睛痒"),
            entry("眼痒","眼睛痒"),entry("眼痛","眼痛"),entry("眼睛疼","眼痛"),entry("眼睛痛","眼痛"),
            entry("牙痛","牙痛"),entry("牙疼","牙痛"),entry("牙龈肿痛","牙龈肿痛"),
            entry("扭伤","扭伤"),entry("崴脚","扭伤"),entry("关节痛","关节痛"),entry("关节疼","关节痛"));
    private static final Pattern SIGNS = Pattern.compile(String.join("|", ALIASES.keySet()));
    private static final String SIGN = "(?:" + URGENT.pattern() + "|" + SIGNS.pattern() + ")";
    // 只有整段都是明确否认的症状列表，才把否定扩展到后续项。前有“不能说”
    // 或后有“持续加重”等描述时，保留并列项供紧急中止规则单独检查。
    private static final String BREAK = "[,，。.!！;；]";
    private static final String MODIFIER = "(?:出现|发生|过|伴随|伴有|有)?";
    private static final String DENIED_LIST = "(?:^|(?<=" + BREAK + "))"
            + "(?:没有|无|否认有?|不伴随?|未见)" + MODIFIER + SIGN
            + "(?:(?:、|和|及|以及|与|或|或者)" + SIGN + ")+(?=$|" + BREAK + ")";
    private static final String DENIED_ONE =
            "(?<!有|没|无|非|不是|否认|是否|排除)"
            + "(?<!(?:不|未|不能|无法|难以|不敢)(?:说|确认|确定|保证|证明|判断)?)"
            + "(?:没有|没|无|不伴随?|否认有?|未见|未|不是|不)" + MODIFIER + SIGN;
    private static final Pattern DENIED = Pattern.compile(DENIED_LIST + "|" + DENIED_ONE);
    private static final Pattern NONE = Pattern.compile("^(没有|无|没|否|没有了|都没有)[。.!！]?$|无其他|没有其[他它]|没有伴随|无伴随");

    static String clean(String text) {
        if (text == null || text.isBlank() || text.length() > 200)
            throw new TriageProblem(400,"BAD_INPUT","请输入一至二百字的模拟情况");
        return Normalizer.normalize(text, Normalizer.Form.NFKC).replaceAll("[\\s\\p{Z}]+","");
    }
    static boolean urgent(String s) {
        return URGENT.matcher(DENIED.matcher(s).replaceAll(" ")).find();
    }

    Interview answer(String line) {
        if (PRIVATE.matcher(line).find()) throw new TriageProblem(400,"PRIVATE_INPUT","请勿输入个人信息");
        var matches=SIGNS.matcher(DENIED.matcher(line).replaceAll(" "));
        var labels=new LinkedHashSet<String>();
        while (matches.find()) labels.add(ALIASES.get(matches.group()));
        String main=symptom.isEmpty() ? labels.stream().findFirst().orElse("") : symptom;
        if (main.isBlank()) throw new TriageProblem(400,"UNKNOWN_SYMPTOM","请用模拟症状描述主要不适，例如咳嗽或皮疹");
        labels.remove(main);
        String time=duration.isEmpty() ? InterviewDuration.extract(line) : duration;
        String other=labels.stream().findFirst().orElse(NONE.matcher(line).find()?"没有":extra);
        var next=new Interview(main,time,other);
        if (next.equals(this)) throw new TriageProblem(400,"MISSING_INPUT",time.isBlank()
                ? "请填写持续时间，例如三天" : "请填写其他模拟症状，或回答没有");
        return next;
    }
    boolean ready() { return !symptom.isEmpty() && !duration.isEmpty() && !extra.isEmpty(); }
}
