// Codex 辅助实现。仅从后端启动配置读取，不通过导诊接口收发密钥或上游地址。
package org.openhis.triage.model;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;
import org.springframework.stereotype.Component;

@Component
final class ModelSettings {
    private final String apiKey;
    private final URI endpoint;
    private final boolean openCode;
    final boolean cloud;
    final String model;
    final int timeoutMs;

    @Autowired
    ModelSettings(ConfigurableEnvironment env) {
        this(profile(env), env.getProperty("his.ai.port", Integer.class, 18089),
                env.getProperty("his.ai.timeout-ms", Integer.class));
    }

    // 地址、密钥与模型必须取自同一配置来源，禁止把旧密钥带到另一个服务。
    private static PropertySource<?> profile(ConfigurableEnvironment env) {
        var keys = List.of("his.ai.mode", "his.ai.base-url", "his.ai.api-key", "his.ai.model");
        for (var source : env.getPropertySources()) {
            // Spring Boot 的合并视图会跨来源按字段取值，跳过它以便核对实际来源。
            if (!source.getName().equals("configurationProperties") && keys.stream().anyMatch(source::containsProperty)) {
                // 单独注入密钥时禁止回退到默认本地地址，必须明确指定接收密钥的服务。
                if (!Objects.toString(source.getProperty("his.ai.api-key"), "").isEmpty()
                        && keys.stream().anyMatch(key -> Objects.toString(source.getProperty(key), "").isBlank())) {
                    throw new IllegalArgumentException("配置 API Key 时须在同一来源填写模式、Base URL 和模型名称");
                }
                return source;
            }
        }
        return new PropertySource.StubPropertySource("localDefaults");
    }

    private ModelSettings(PropertySource<?> source, int port, Integer timeout) {
        this(Objects.toString(source.getProperty("his.ai.mode"), "local"),
                Objects.toString(source.getProperty("his.ai.base-url"), ""),
                Objects.toString(source.getProperty("his.ai.api-key"), ""),
                Objects.toString(source.getProperty("his.ai.model"), ""), port, timeout);
    }

    ModelSettings(String mode, String baseUrl, String apiKey, String name, int port, Integer timeout) {
        cloud = switch (mode.strip().toLowerCase(Locale.ROOT)) {
            case "local" -> false;
            case "cloud" -> true;
            default -> throw new IllegalArgumentException("HIS_AI_MODE 只支持 local 或 cloud");
        };
        if (cloud && (baseUrl.isBlank() || name.isBlank() || apiKey.isBlank())) {
            throw new IllegalArgumentException("云端模式必须配置 Base URL、API Key 和模型名称");
        }
        if (!apiKey.matches("[!-~]{0,4096}") || apiKey.contains("\\") || apiKey.contains("$")) {
            throw new IllegalArgumentException("API Key 格式无效");
        }
        this.apiKey = apiKey;
        model = name.isEmpty() ? "his-local" : name;
        if (!model.matches("[!-~]{1,200}") || model.contains("#") || model.contains("\\") || model.contains("$")) {
            throw new IllegalArgumentException("模型名称格式无效");
        }
        timeoutMs = timeout == null ? (cloud ? 20000 : 10000) : timeout;
        if (timeoutMs <= 0) throw new IllegalArgumentException("推理超时必须为正毫秒数");
        var base = baseUrl.isEmpty() ? "http://127.0.0.1:" + port + "/v1" : baseUrl;
        endpoint = endpoint(base, cloud);
        openCode = cloud && endpoint.getHost().equalsIgnoreCase("opencode.ai");
    }

    private static URI endpoint(String base, boolean cloud) {
        if (!base.matches("[!-~]+") || base.contains("$")) throw invalidUrl();
        URI url;
        try {
            url = URI.create(base.strip().replaceAll("/+$", ""));
        } catch (IllegalArgumentException ignored) {
            throw invalidUrl();
        }
        if (url.getHost() == null || url.getRawUserInfo() != null || url.getRawQuery() != null
                || url.getRawFragment() != null || url.getPort() == 0 || url.getPort() > 65535
                || url.getRawAuthority().endsWith(":") || url.getPath().toLowerCase(Locale.ROOT).contains("/chat/completions")) {
            throw invalidUrl();
        }
        var host = url.getHost().toLowerCase(Locale.ROOT);
        boolean loopback = host.equals("127.0.0.1") || host.equals("localhost") || host.equals("[::1]");
        boolean https = "https".equalsIgnoreCase(url.getScheme());
        if (cloud ? (!https || localAddress(host)) : (!loopback || !(https || "http".equalsIgnoreCase(url.getScheme())))) {
            throw invalidUrl();
        }
        return URI.create(url + "/chat/completions");
    }

    private static boolean localAddress(String host) {
        // 仅解析数字形式的 IP。域名由 HTTPS 客户端在实际发起请求时解析。
        if (host.startsWith("[") || host.matches("[0-9.]+")) {
            try {
                var address = InetAddress.getByName(host);
                return address.isLoopbackAddress() || address.isAnyLocalAddress();
            } catch (UnknownHostException ignored) {
                throw invalidUrl();
            }
        }
        return host.matches("(?:.*[.])?localhost[.]?");
    }

    private static IllegalArgumentException invalidUrl() {
        return new IllegalArgumentException("Base URL 无效。本机限回环地址，云端须用 HTTPS，请填写不含凭据、查询和片段的 API 根路径");
    }

    HttpRequest request(String payload, UUID conversation) {
        var builder = HttpRequest.newBuilder(endpoint).timeout(Duration.ofMillis(timeoutMs))
                .header("Content-Type", "application/json").header("User-Agent", "neu-his-triage/1.0");
        if (!apiKey.isEmpty()) builder.header("Authorization", "Bearer " + apiKey);
        if (openCode) builder.header("x-opencode-session", conversation.toString());
        return builder.POST(HttpRequest.BodyPublishers.ofString(payload)).build();
    }

    // OpenCode 有时为完整的原生工具调用标记 stop。调用体仍需通过全部校验。
    boolean completedToolCall(String reason) {
        return "tool_calls".equals(reason) || (openCode && "stop".equals(reason));
    }

    boolean disableThinking() {
        return openCode && model.startsWith("deepseek-");
    }
}
