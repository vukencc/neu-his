// Codex 辅助实现。只使用不含用户原文、凭据或模型响应的公开提示。
package org.openhis.triage;

public final class TriageProblem extends RuntimeException {
    private final int status;
    private final String code;

    public TriageProblem(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }
    public int status() { return status; }
    public String code() { return code; }
}
