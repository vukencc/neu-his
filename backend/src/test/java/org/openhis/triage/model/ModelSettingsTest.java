// Codex 辅助编写。检查离线构造的请求，示例值不连接任何模型供应商。
package org.openhis.triage.model;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModelSettingsTest {
    private static final String SAMPLE = "synthetic-test-value";
    private static final String GO = "https://opencode.ai/inference/go/openai/v1";

    @Test
    void localDefaultsAndPortRemainCompatible() {
        var env = new MockEnvironment();
        var defaults = new ModelSettings(env);
        var request = defaults.request("{}", UUID.randomUUID());
        assertThat(request.uri().toString()).isEqualTo("http://127.0.0.1:18089/v1/chat/completions");
        assertThat(defaults.model).isEqualTo("his-local");
        assertThat(defaults.timeoutMs).isEqualTo(10000);
        assertThat(request.headers().firstValue("Authorization")).isEmpty();
        assertThat(request.headers().firstValue("x-opencode-session")).isEmpty();
        env.setProperty("his.ai.port", "18888");
        assertThat(new ModelSettings(env).request("{}", UUID.randomUUID()).uri().getPort()).isEqualTo(18888);
    }

    @Test
    void settingsPreserveApiPrefixAndOnlyOpenCodeReceivesConversationId() {
        var env = new MockEnvironment().withProperty("his.ai.mode", "cloud")
                .withProperty("his.ai.base-url", GO + "/").withProperty("his.ai.api-key", SAMPLE)
                .withProperty("his.ai.model", "deepseek-v4.1-flash");
        var go = new ModelSettings(env);
        var id = UUID.randomUUID();
        var request = go.request("{}", id);
        assertThat(request.uri().toString()).isEqualTo(GO + "/chat/completions");
        assertThat(request.headers().firstValue("Authorization")).contains("Bearer " + SAMPLE);
        assertThat(request.headers().firstValue("x-opencode-session")).contains(id.toString());
        assertThat(go.timeoutMs).isEqualTo(20000);
        assertThat(go.disableThinking()).isTrue();
        assertThat(go.toString()).doesNotContain(SAMPLE);
        env.setProperty("his.ai.base-url", "https://api.example.org/compatible/v1");
        var other = new ModelSettings(env);
        assertThat(other.request("{}", id).headers().firstValue("x-opencode-session")).isEmpty();
        assertThat(other.disableThinking()).isFalse();
        assertThat(other.completedToolCall("stop")).isFalse();
    }

    @Test
    void neverForwardsAnExistingKeyWhenOnlyTheAddressIsOverridden() {
        var env = new MockEnvironment().withProperty("his.ai.mode", "cloud")
                .withProperty("his.ai.base-url", GO).withProperty("his.ai.api-key", SAMPLE)
                .withProperty("his.ai.model", "demo");
        env.getPropertySources().addFirst(new MapPropertySource("operator", Map.of(
                "his.ai.mode", "cloud", "his.ai.base-url", "https://other.example.org/v1", "his.ai.model", "demo")));
        assertThatThrownBy(() -> new ModelSettings(env)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining(SAMPLE);
        env.getPropertySources().addFirst(new MapPropertySource("localOverride", Map.of(
                "his.ai.base-url", "http://localhost:8081/v1")));
        var req = new ModelSettings(env).request("{}", UUID.randomUUID());
        assertThat(req.uri().getPort()).isEqualTo(8081);
        assertThat(req.headers().firstValue("Authorization")).isEmpty();
    }

    @Test
    void credentialsRequireAnExplicitDestinationInTheSameSource() {
        var env = new MockEnvironment().withProperty("his.ai.mode", "cloud")
                .withProperty("his.ai.base-url", GO).withProperty("his.ai.api-key", "previous")
                .withProperty("his.ai.model", "demo");
        for (var partial : List.<Map<String, Object>>of(
                Map.of("his.ai.api-key", SAMPLE),
                Map.of("his.ai.mode", "local", "his.ai.api-key", SAMPLE, "his.ai.model", "demo"),
                Map.of("his.ai.base-url", "http://localhost:8081/v1", "his.ai.api-key", SAMPLE, "his.ai.model", "demo"),
                Map.of("his.ai.mode", "local", "his.ai.base-url", "http://localhost:8081/v1", "his.ai.api-key", SAMPLE))) {
            env.getPropertySources().addFirst(new MapPropertySource("override", partial));
            assertThatThrownBy(() -> new ModelSettings(env)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageNotContaining(SAMPLE).hasMessageNotContaining("previous");
        }
        env.getPropertySources().addFirst(new MapPropertySource("override", Map.of(
                "his.ai.mode", "local", "his.ai.base-url", "http://localhost:8081/v1",
                "his.ai.api-key", SAMPLE, "his.ai.model", "demo")));
        var request = new ModelSettings(env).request("{}", UUID.randomUUID());
        assertThat(request.uri().getPort()).isEqualTo(8081);
        assertThat(request.headers().firstValue("Authorization")).contains("Bearer " + SAMPLE);
    }

    @Test
    void refusesMixedModesUnsafeUrlAndMissingRequiredValuesWithoutEchoingCredentials() {
        for (String bad : List.of("http://api.example.org", "https://localhost.", "https://127.0.0.2",
                "https://[::1]", "https://[::ffff:127.0.0.1]", "https://0.0.0.0", "",
                "https://example.org/v1/chat/completions", "https://example.org:65536",
                "https://" + SAMPLE + "@api.example.org", "https://example.org?key=" + SAMPLE,
                "https://example.org/#fragment", "invalid " + SAMPLE)) {
            reject("cloud", bad, SAMPLE, "name");
        }
        reject("local", GO, SAMPLE, "name");
        reject("auto", GO, SAMPLE, "name");
        reject("cloud", GO, "", "name");
        reject("cloud", GO, SAMPLE, "");
        reject("cloud", GO, SAMPLE + "\r\n", "name");
        reject("cloud", GO, SAMPLE, "bad\nname");
    }

    private void reject(String mode, String url, String key, String name) {
        assertThatThrownBy(() -> new ModelSettings(mode, url, key, name, 18089, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining(SAMPLE).hasNoCause();
    }
}
