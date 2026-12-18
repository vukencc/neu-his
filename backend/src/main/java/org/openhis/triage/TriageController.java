// Codex 辅助实现。请求只接受契约声明的字段和 JSON 类型，所有状态操作均由服务端核验。
package org.openhis.triage;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;

import static org.openhis.triage.TriageSessions.*;

@RestController
@RequestMapping("/api/v1/triage")
class TriageController {
    private final TriageService service;
    private final TriageSessions sessions;

    TriageController(TriageService service, TriageSessions sessions) {
        this.service = service;
        this.sessions = sessions;
    }

    @PostMapping("/sessions")
    Start start(@RequestBody JsonNode body) {
        fields(body);
        return service.start();
    }

    @GetMapping("/state")
    State current(@RequestHeader(name = "Authorization", required = false) String auth) {
        return sessions.use(auth, Session::snapshot);
    }

    @DeleteMapping("/sessions/current")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void end(@RequestHeader(name = "Authorization", required = false) String auth) {
        sessions.end(auth);
    }

    @PostMapping("/messages")
    State message(@RequestHeader(name = "Authorization", required = false) String auth, @RequestBody JsonNode body) {
        fields(body, "revision", "text");
        if (!body.get("text").isTextual()) throw invalid();
        return service.message(auth, revision(body), body.get("text").textValue());
    }

    @PostMapping("/departments/select")
    State department(@RequestHeader(name = "Authorization", required = false) String auth, @RequestBody JsonNode body) {
        fields(body, "revision", "departmentId");
        return service.selectDepartment(auth, revision(body), positiveId(body.get("departmentId")));
    }

    @PostMapping("/slots/select")
    State slot(@RequestHeader(name = "Authorization", required = false) String auth, @RequestBody JsonNode body) {
        fields(body, "revision", "slotId");
        return service.selectSlot(auth, revision(body), positiveId(body.get("slotId")));
    }

    @PostMapping("/confirm")
    State confirm(@RequestHeader(name = "Authorization", required = false) String auth, @RequestBody JsonNode body) {
        fields(body, "revision", "confirmationId", "confirmed");
        var id = body.get("confirmationId");
        var confirmed = body.get("confirmed");
        if (!id.isTextual() || !confirmed.isBoolean()) throw invalid();
        return service.confirm(auth, revision(body), id.textValue(), confirmed.booleanValue());
    }

    private static void fields(JsonNode body, String... names) {
        if (!body.isObject() || body.size() != names.length) throw invalid();
        for (String name : names) if (!body.hasNonNull(name)) throw invalid();
    }

    private static long positiveId(JsonNode value) {
        if (!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() <= 0) throw invalid();
        return value.longValue();
    }

    private static int revision(JsonNode body) {
        var value = body.get("revision");
        if (!value.isIntegralNumber() || !value.canConvertToInt() || value.intValue() < 0) throw invalid();
        return value.intValue();
    }

    private static TriageProblem invalid() {
        return new TriageProblem(400, "BAD_INPUT", "请核对请求字段和数据格式");
    }

    record ErrorBody(String code, String message) {}

    @ExceptionHandler(TriageProblem.class)
    ResponseEntity<ErrorBody> problem(TriageProblem failure) {
        return ResponseEntity.status(failure.status()).body(new ErrorBody(failure.code(), failure.getMessage()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorBody> invalidJson() {
        return problem(invalid());
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    ErrorBody unavailable() {
        return new ErrorBody("INTERNAL_ERROR", "服务暂时异常，请稍后查询会话状态");
    }
}
