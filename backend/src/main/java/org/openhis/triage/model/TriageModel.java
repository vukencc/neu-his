// Codex 辅助实现。教学模拟三端共用后端模型配置，模型无数据库权限。
package org.openhis.triage.model;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.openhis.triage.InterviewDuration;
import org.openhis.triage.TriageProblem;
import org.openhis.triage.schedule.Slot;
import org.springframework.stereotype.Component;

@Component
public class TriageModel {
    private static final String BOOK = "book_appointment";
    private static final List<String> DEPARTMENTS = List.of("内科", "外科", "皮肤科", "耳鼻喉科", "眼科", "口腔科");
    private final ObjectMapper json;
    private final ObjectReader strict;
    private final HttpClient client;
    private final ModelSettings settings;

    TriageModel(ObjectMapper json, ModelSettings settings) {
        this.settings = settings;
        this.json = json;
        this.strict = json.reader().with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        this.client = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY)
                .followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(settings.cloud ? 8 : 2)).build();
    }

    public String question(String symptom, String duration, UUID conversation) {
        var choices = symptom.isBlank() ? List.of("您主要哪里不舒服？", "请说说最困扰您的症状是什么？")
                : duration.isBlank() ? List.of("这种不适持续多久了？", "这些症状出现多长时间了？")
                : List.of("还有其他伴随症状吗？", "除了上述症状，还有其他不舒服的地方吗？");
        var summary = symptom.isBlank() ? "主诉未说明" : "主诉：" + complaint(symptom);
        return choose("模拟挂号问询。只选一句问题，询问尚未提供的信息。", summary + "，时长：" + time(duration),
                "question", choices, conversation);
    }

    public long recommend(String symptom, String duration, String extra, UUID conversation) {
        var summary = "主诉：" + complaint(symptom) + "，时长：" + time(duration)
                + "，伴随：" + accompanying(extra) + "。";
        var label = choose(TeachingCatalog.guide(), summary, "department", DEPARTMENTS, conversation);
        // 仅复核合法但与教学主诉冲突的结果。复核仍须通过模型和候选校验。
        var expected = TeachingCatalog.department(symptom, label);
        if (!label.equals(expected)) {
            label = choose(TeachingCatalog.guide(), summary, "department", List.of(expected), conversation);
        }
        return DEPARTMENTS.indexOf(label) + 1L;
    }

    public List<Long> rank(String symptom, String duration, String extra, List<Slot> available, UUID conversation) {
        // 仅暴露排班专长与可预约编号。由模型选首组，服务端保留全部候选的原有相对顺序。
        var all = new LinkedHashSet<Long>();
        var groups = new LinkedHashMap<String, List<Long>>();
        for (var slot : available) {
            if (slot.id() > 0 && slot.remaining() > 0 && all.add(slot.id())) {
                groups.computeIfAbsent(slot.specialty(), ignored -> new ArrayList<>()).add(slot.id());
            }
        }
        if (all.isEmpty()) return List.of();
        var options = new LinkedHashMap<String, List<Long>>();
        groups.forEach((name, ids) -> options.put(name + " " + ids.stream().map(String::valueOf)
                .collect(Collectors.joining(",")), ids));
        var prompt = "目前有以下专长与可约排班号：\n" + String.join("\n", options.keySet())
                + "\n时长：" + time(duration) + "，伴随：" + accompanying(extra) + "。主诉：" + complaint(symptom);
        var selected = choose("根据主诉选择最匹配的医生专长和排班号。", prompt, "specialty", List.copyOf(options.keySet()), conversation);
        var ordered = new LinkedHashSet<>(TeachingCatalog.preferred(symptom, groups, options.get(selected)));
        ordered.addAll(all);
        return List.copyOf(ordered);
    }

    // 仅在调用方已确认预约后使用。只返回模型提供的调用编号，由调用方复核并执行挂号。
    public String bookingTool(long slotId, UUID conversation) {
        if (slotId <= 0) throw new TriageProblem(400, "INVALID_SLOT", "排班号无效。");
        var function = Map.of("name", BOOK, "description", "预约用户已确认的排班",
                "parameters", schema("slotId", "integer", List.of(slotId)));
        var choice = infer(conversation, "只调用预约工具，不输出文字。", "预约已确认的排班 " + slotId, Map.of(
                "tools", List.of(Map.of("type", "function", "function", function)),
                "tool_choice", Map.of("type", "function", "function", Map.of("name", BOOK))));
        return checkedBooking(choice, slotId);
    }

    String checkedBooking(JsonNode choice, long slotId) {
        var message = choice.path("message");
        var calls = message.path("tool_calls");
        var call = calls.path(0);
        var fn = call.path("function");
        var content = message.path("content");
        var id = call.path("id").textValue();
        if (!settings.completedToolCall(choice.path("finish_reason").textValue())
                || !(content.isMissingNode() || content.isNull() || (content.isTextual() && content.textValue().isBlank()))
                || !calls.isArray() || calls.size() != 1 || !"function".equals(call.path("type").textValue())
                || !BOOK.equals(fn.path("name").textValue()) || id == null || !id.matches("[a-zA-Z0-9_-]{1,128}")) {
            throw invalid();
        }
        var args = parse(fn.path("arguments").textValue());
        var target = args.path("slotId");
        if (args.size() != 1 || !target.isIntegralNumber() || !target.canConvertToLong() || target.longValue() != slotId) {
            throw invalid();
        }
        return id;
    }

    private static String complaint(String symptom) {
        if (!TeachingCatalog.symptoms().contains(symptom)) throw new TriageProblem(400, "UNKNOWN_SYMPTOM", "请使用支持的模拟症状。");
        return symptom;
    }

    private static String time(String duration) {
        return InterviewDuration.isValid(duration) ? duration : "未说明";
    }

    private static String accompanying(String extra) {
        if ("没有".equals(extra)) return "没有";
        var keyword = extra.replaceFirst("^伴有?", "");
        return TeachingCatalog.symptoms().contains(keyword) ? keyword : "未说明";
    }

    private Map<String, Object> schema(String key, String type, List<?> options) {
        return Map.of("type", "object", "properties", Map.of(key, Map.of("type", type, "enum", options)),
                "required", List.of(key), "additionalProperties", false);
    }

    private String choose(String system, String prompt, String key, List<String> options, UUID conversation) {
        if (settings.cloud) {
            system += "仅输出一个 JSON 对象，唯一字段为 " + key + "，值必须逐字匹配以下候选之一：" + json.valueToTree(options);
        }
        var format = Map.of("type", "json_schema", "json_schema", Map.of("name", "triage",
                "strict", true, "schema", schema(key, "string", options)));
        var choice = infer(conversation, system, prompt, Map.of("response_format", format));
        var message = choice.path("message");
        if (!"stop".equals(choice.path("finish_reason").textValue()) || message.hasNonNull("tool_calls")) throw invalid();
        var result = parse(message.path("content").textValue());
        var value = result.path(key).textValue();
        if (result.size() != 1 || value == null || !options.contains(value)) throw invalid();
        return value;
    }

    private JsonNode infer(UUID conversation, String system, String prompt, Map<String, Object> controls) {
        var payload = json.createObjectNode().put("model", settings.model).put("temperature", 0).put("max_tokens", 120);
        payload.putArray("messages").addObject().put("role", "system").put("content", system);
        payload.withArray("messages").addObject().put("role", "user").put("content", prompt);
        controls.forEach((key, value) -> payload.set(key, json.valueToTree(value)));
        if (settings.disableThinking()) payload.putObject("thinking").put("type", "disabled");
        var request = settings.request(payload.toString(), conversation);
        var future = client.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        try {
            var response = future.get(settings.timeoutMs, TimeUnit.MILLISECONDS);
            if (response.statusCode() != 200) throw offline();
            var choices = parse(response.body()).path("choices");
            var choice = choices.path(0);
            if (!choices.isArray() || choices.size() != 1
                    || !"assistant".equals(choice.path("message").path("role").textValue())) throw invalid();
            return choice;
        } catch (TimeoutException e) {
            future.cancel(true);
            throw timeout();
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw offline();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof HttpTimeoutException) throw timeout();
            throw offline();
        }
    }

    private JsonNode parse(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 32768) throw invalid();
        try {
            return strict.readTree(raw);
        } catch (JsonProcessingException e) {
            throw invalid();
        }
    }

    private static TriageProblem invalid() {
        return new TriageProblem(502, "MODEL_INVALID", "模型返回内容无效，请重试。");
    }

    private static TriageProblem offline() {
        return new TriageProblem(503, "MODEL_OFFLINE", "分诊模型暂不可用，请检查服务后重试。");
    }

    private static TriageProblem timeout() {
        return new TriageProblem(504, "MODEL_TIMEOUT", "分诊模型响应超时，请稍后重试。");
    }
}
