package io.sourceripple.config;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import io.sourceripple.service.assessment.ChangeClassifier;
import io.sourceripple.service.assessment.ClaudeChangeClassifier;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** Builds the Claude client only when change labels are switched on. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "sourceripple.ai.enabled", havingValue = "true")
public class AiConfig {

    @Bean
    AnthropicClient anthropicClient(SourceRippleProperties properties) {
        // fromEnv also finds a local `ant auth login` profile, and ANTHROPIC_API_KEY wins when it is set.
        AnthropicOkHttpClient.Builder builder = AnthropicOkHttpClient.builder()
                .fromEnv()
                .timeout(Duration.ofSeconds(60))
                .maxRetries(2);
        String key = properties.ai().apiKey();
        if (key != null && !key.isBlank()) {
            builder.apiKey(key);
        }

        return builder.build();
    }

    @Bean
    ChangeClassifier changeClassifier(AnthropicClient client, SourceRippleProperties properties, JsonMapper json) {
        return new ClaudeChangeClassifier(client, properties.ai().model(), json);
    }
}
