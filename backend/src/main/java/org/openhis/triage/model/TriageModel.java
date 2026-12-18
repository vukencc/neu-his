// Codex 辅助实现。教学模拟只接本机推理，模型无数据库权限。
package org.openhis.triage.model;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.openhis.triage.TriageProblem;
import org.openhis.triage.schedule.Slot;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class TriageModel {
    private static final String BOOK = "book_appointment";
    private static final List<String> DEPARTMENTS = List.of("内科", "外科", "皮肤科", "耳鼻喉科", "眼科", "口腔科");
    private static final Set<String> SYMPTOMS = Set.of("咳嗽", "发热", "腹痛", "头痛", "咽痛", "耳痛", "鼻塞",
            "皮疹", "皮肤瘙痒", "眼睛痒", "眼痛", "牙痛", "牙龈肿痛", "扭伤", "关节痛");
    private static final Pattern DURATION = Pattern.compile(
            "(?:[0-9]{1,3}|[半一二两三四五六七八九十百]{1,4})个?(?:分钟|小时|天|日|周|星期|月|年)|今天|昨天");
    private final ObjectMapper json;
    private final ObjectReader strict;
    private final HttpClient client;
    private final URI endpoint;
    private final int timeoutMs;

    public TriageModel(ObjectMapper json, @Value("${his.ai.port:18089}") int port,
                       @Value("${his.ai.timeout-ms:10000}") int timeoutMs) {
        this.json = json;
        this.strict = json.reader().with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        this.client = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY)
                .followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(2)).build();
        this.endpoint = URI.create("http://127.0.0.1:" + port + "/v1/chat/completions");
        this.timeoutMs = timeoutMs;
    }

    public String question(String symptom, String duration) {
        var choices = symptom.isBlank() ? List.of("您主要哪里不舒服？", "请说说最困扰您的症状是什么？")
                : duration.isBlank() ? List.of("这种不适持续多久了？", "这些症状出现多长时间了？")
                : List.of("还有其他伴随症状吗？", "除了上述症状，还有其他不舒服的地方吗？");
        var summary = symptom.isBlank() ? "主诉未说明" : "主诉：" + complaint(symptom);
        return choose("模拟挂号问询。只选一句问题，询问尚未提供的信息。", summary + "，时长：" + time(duration),
                "question", choices);
    }

    public long recommend(String symptom, String duration, String extra) {
        var guide = "你是模拟挂号分诊助手。仅根据主诉选择匹配的科室名称。内科：咳嗽、发热、头痛、腹痛；"
                + "皮肤科：皮疹、皮肤瘙痒；耳鼻喉科：耳痛、鼻塞、咽痛；眼科：眼睛痒、眼痛；"
                + "口腔科：牙痛、牙龈肿痛；外科：扭伤、关节痛、外伤。";
        var label = choose(guide, "主诉：" + complaint(symptom) + "，时长：" + time(duration)
                + "，伴随：" + accompanying(extra) + "。", "department", DEPARTMENTS);
        return DEPARTMENTS.indexOf(label) + 1L;
    }

    public List<Long> rank(String symptom, String duration, String extra, List<Slot> available) {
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
        var selected = choose("根据主诉选择最匹配的医生专长和排班号。", prompt, "specialty", List.copyOf(options.keySet()));
        var ordered = new LinkedHashSet<>(options.get(selected));
        ordered.addAll(all);
        return List.copyOf(ordered);
    }

    // 仅在调用方已确认预约后使用。只返回模型提供的调用编号，由调用方复核并执行挂号。
    public String bookingTool(long slotId) {
        if (slotId <= 0) throw new TriageProblem(400, "INVALID_SLOT", "排班号无效。");
        var function = Map.of("name", BOOK, "description", "预约用户已确认的排班",
                "parameters", schema("slotId", "integer", List.of(slotId)));
        var choice = infer("只调用预约工具，不输出文字。", "预约已确认的排班 " + slotId, Map.of(
                "tools", List.of(Map.of("type", "function", "function", function)),
                "tool_choice", Map.of("type", "function", "function", Map.of("name", BOOK))));
        var message = choice.path("message");
        var calls = message.path("tool_calls");
        var call = calls.path(0);
        var fn = call.path("function");
        var content = message.path("content");
        var id = call.path("id").textValue();
        if (!"tool_calls".equals(choice.path("finish_reason").textValue())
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
        if (!SYMPTOMS.contains(symptom)) throw new TriageProblem(400, "UNKNOWN_SYMPTOM", "请使用支持的模拟症状。");
        return symptom;
    }

    private static String time(String duration) {
        return DURATION.matcher(duration).matches() ? duration : "未说明";
    }

    private static String accompanying(String extra) {
        if ("没有".equals(extra)) return "没有";
        var keyword = extra.replaceFirst("^伴有?", "");
        return SYMPTOMS.contains(keyword) ? keyword : "未说明";
    }

    private Map<String, Object> schema(String key, String type, List<?> options) {
        return Map.of("type", "object", "properties", Map.of(key, Map.of("type", type, "enum", options)),
                "required", List.of(key), "additionalProperties", false);
    }

    private String choose(String system, String prompt, String key, List<String> options) {
        var format = Map.of("type", "json_schema", "json_schema", Map.of("name", "triage",
                "strict", true, "schema", schema(key, "string", options)));
        var choice = infer(system, prompt, Map.of("response_format", format));
        var message = choice.path("message");
        if (!"stop".equals(choice.path("finish_reason").textValue()) || message.hasNonNull("tool_calls")) throw invalid();
        var result = parse(message.path("content").textValue());
        var value = result.path(key).textValue();
        if (result.size() != 1 || value == null || !options.contains(value)) throw invalid();
        return value;
    }

    private JsonNode infer(String system, String prompt, Map<String, Object> controls) {
        var payload = json.createObjectNode().put("model", "his-local").put("temperature", 0).put("max_tokens", 120);
        payload.putArray("messages").addObject().put("role", "system").put("content", system);
        payload.withArray("messages").addObject().put("role", "user").put("content", prompt);
        controls.forEach((key, value) -> payload.set(key, json.valueToTree(value)));
        var request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofMillis(timeoutMs))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload.toString())).build();
        var future = client.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        try {
            var response = future.get(timeoutMs, TimeUnit.MILLISECONDS);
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
        return new TriageProblem(503, "MODEL_OFFLINE", "本机分诊模型暂不可用，请检查服务后重试。");
    }

    private static TriageProblem timeout() {
        return new TriageProblem(504, "MODEL_TIMEOUT", "本机分诊模型响应超时，请稍后重试。");
    }
}
