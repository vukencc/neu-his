// Codex 辅助实现。问询提取和发送给模型前的校验共用同一份时长规则。
package org.openhis.triage;

import java.util.regex.Pattern;

public final class InterviewDuration {
    private InterviewDuration() {}

    // 仅接受正数，整数和小数各最多三位。边界防止从无效数字中截取末尾几位。
    private static final Pattern TAG = Pattern.compile(
            "(?<![0-9.+/点-])(?<![0-9],)(?:[1-9][0-9]{0,2}(?:\\.[0-9]{1,3})?"
            + "|0\\.(?=[0-9]{0,2}[1-9])[0-9]{1,3}|[半一二两三四五六七八九十百]{1,4})"
            + "个?(?:分钟|小时|天|日|周|星期|月|年)|今天|昨天");

    static String extract(String line) {
        var match = TAG.matcher(line);
        return match.find() ? match.group() : "";
    }

    public static boolean isValid(String value) {
        return value != null && TAG.matcher(value).matches();
    }
}
