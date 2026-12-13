package io.sourceripple.service.assessment;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.models.messages.ContentBlock;
import com.anthropic.models.messages.JsonOutputFormat;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import tools.jackson.databind.json.JsonMapper;

/**
 * Asks Claude for a label through the Messages API. The request carries no tools and asks for a fixed JSON shape,
 * so the only thing the model can do with a page's text is describe it.
 */
public class ClaudeChangeClassifier implements ChangeClassifier {

    static final String FALLBACK_BETA = "server-side-fallback-2026-07-01";
    private static final long MAX_TOKENS = 4_096L;

    private static final JsonOutputFormat.Schema SCHEMA = JsonOutputFormat.Schema.builder()
            .putAdditionalProperty("type", JsonValue.from("object"))
            .putAdditionalProperty("properties", JsonValue.from(Map.of(
                    "label", Map.of("type", "string", "enum", List.of("BREAKING", "BEHAVIOUR_CHANGE", "COSMETIC")),
                    "summary", Map.of("type", "string"))))
            .putAdditionalProperty("required", JsonValue.from(List.of("label", "summary")))
            .putAdditionalProperty("additionalProperties", JsonValue.from(false))
            .build();

    private final AnthropicClient client;
    private final String model;
    private final JsonMapper json;

    public ClaudeChangeClassifier(AnthropicClient client, String model, JsonMapper json) {
        this.client = client;
        this.model = model;
        this.json = json;
    }

    @Override
    public AssessmentResult assess(AssessmentInput input) {
        MessageCreateParams params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(MAX_TOKENS)
                .system(AssessmentPrompt.SYSTEM)
                .addUserMessage(AssessmentPrompt.user(input))
                .outputConfig(OutputConfig.builder()
                        .effort(OutputConfig.Effort.LOW)
                        .format(JsonOutputFormat.builder().schema(SCHEMA).build())
                        .build())
                // If a safety check declines the request, the API retries it on a suitable model by itself.
                .putAdditionalHeader("anthropic-beta", FALLBACK_BETA)
                .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))
                .build();

        Message message = send(params);
        StopReason stop = message.stopReason().orElse(null);
        if (StopReason.REFUSAL.equals(stop)) {
            throw new AssessmentException("The model declined to label this change.", false);
        }
        if (StopReason.MAX_TOKENS.equals(stop)) {
            throw new AssessmentException("The answer was cut off.", true);
        }

        String text = message.content().stream()
                .flatMap(block -> block.text().stream())
                .map(block -> block.text())
                .collect(Collectors.joining());
        return AssessmentParser.parse(text, message.model().asString(), json);
    }

    private Message send(MessageCreateParams params) {
        try {
            return client.messages().create(params);
        } catch (RateLimitException limited) {
            throw new AssessmentException("The Claude API rate limit was reached.", true, limited);
        } catch (AnthropicServiceException failed) {
            boolean retryable = failed.statusCode() >= 500 || failed.statusCode() == 408 || failed.statusCode() == 409;
            throw new AssessmentException("The Claude API answered " + failed.statusCode() + ".", retryable, failed);
        } catch (AnthropicIoException network) {
            throw new AssessmentException("The Claude API could not be reached.", true, network);
        } catch (AnthropicException other) {
            throw new AssessmentException("The Claude API call failed.", false, other);
        }
    }
}
