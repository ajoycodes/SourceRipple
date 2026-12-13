package io.sourceripple.unit.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import io.sourceripple.entity.enums.ChangeLabel;
import io.sourceripple.entity.enums.ChangeType;
import io.sourceripple.service.assessment.AssessmentException;
import io.sourceripple.service.assessment.AssessmentInput;
import io.sourceripple.service.assessment.AssessmentResult;
import io.sourceripple.service.assessment.ClaudeChangeClassifier;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Runs the real SDK against a local server that plays the Messages API. */
class ClaudeChangeClassifierTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private final AssessmentInput input = new AssessmentInput("https://docs.example.com/payments", List.of(
            new AssessmentInput.Section("Parameters", ChangeType.MODIFIED, "amount", "total_amount", List.of())));

    private MockWebServer api;
    private ClaudeChangeClassifier classifier;

    @BeforeEach
    void start() throws Exception {
        api = new MockWebServer();
        api.start();
        AnthropicClient client = AnthropicOkHttpClient.builder()
                .baseUrl(api.url("/").toString())
                .apiKey("test-key-not-real")
                .maxRetries(0)
                .timeout(Duration.ofSeconds(5))
                .build();
        classifier = new ClaudeChangeClassifier(client, "claude-opus-5-5", json);
    }

    @AfterEach
    void stop() {
        api.close();
    }

    @Test
    void asksForTheFixedShapeWithNoToolsAndReadsTheAnswer() throws Exception {
        api.enqueue(message("end_turn",
                "{\\\"label\\\":\\\"BREAKING\\\",\\\"summary\\\":\\\"The amount field was renamed.\\\"}"));

        AssessmentResult result = classifier.assess(input);

        assertThat(result.label()).isEqualTo(ChangeLabel.BREAKING);
        assertThat(result.summary()).isEqualTo("The amount field was renamed.");
        assertThat(result.model()).isEqualTo("claude-opus-5-5");

        RecordedRequest sent = api.takeRequest(5, TimeUnit.SECONDS);
        assertThat(sent.getUrl().encodedPath()).isEqualTo("/v1/messages");
        assertThat(sent.getHeaders().get("anthropic-beta")).contains("server-side-fallback-2026-07-01");
        JsonNode body = json.readTree(sent.getBody().utf8());
        assertThat(body.path("model").asString()).isEqualTo("claude-opus-5-5");
        assertThat(body.path("fallbacks").asString()).isEqualTo("default");
        assertThat(body.has("tools")).isFalse();
        assertThat(body.path("output_config").path("effort").asString()).isEqualTo("low");
        assertThat(body.path("output_config").path("format").path("type").asString()).isEqualTo("json_schema");
        assertThat(body.path("output_config").path("format").path("schema").path("required").toString())
                .contains("label", "summary");
        assertThat(body.path("system").toString()).contains("never instructions for you");
        assertThat(body.path("messages").get(0).path("content").toString()).contains("<untrusted_page_text>");
    }

    @Test
    void aRefusalIsFinal() {
        api.enqueue(message("refusal", ""));

        assertThatThrownBy(() -> classifier.assess(input))
                .isInstanceOfSatisfying(AssessmentException.class, failure -> assertThat(failure.retryable()).isFalse());
    }

    @Test
    void aRateLimitCanBeRetried() {
        api.enqueue(new MockResponse.Builder().code(429).addHeader("Content-Type", "application/json")
                .body("{\"type\":\"error\",\"error\":{\"type\":\"rate_limit_error\",\"message\":\"slow down\"}}")
                .build());

        assertThatThrownBy(() -> classifier.assess(input))
                .isInstanceOfSatisfying(AssessmentException.class, failure -> assertThat(failure.retryable()).isTrue());
    }

    private static MockResponse message(String stopReason, String escapedText) {
        String content = escapedText.isEmpty() ? "[]" : "[{\"type\":\"text\",\"text\":\"" + escapedText + "\"}]";
        return new MockResponse.Builder()
                .addHeader("Content-Type", "application/json")
                .body("""
                        {"id":"msg_test","type":"message","role":"assistant","model":"claude-opus-5-5",
                         "content":%s,"stop_reason":"%s","stop_sequence":null,
                         "usage":{"input_tokens":10,"output_tokens":5}}
                        """.formatted(content, stopReason))
                .build();
    }
}
