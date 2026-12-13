package io.sourceripple.config;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties(prefix = "sourceripple")
public record SourceRippleProperties(
        String publicBaseUrl,
        String encryptionKey,
        String tickToken,
        Admin admin,
        Metrics metrics,
        Scheduler scheduler,
        Workspace workspace,
        Watches watches,
        Fetch fetch,
        Webhooks webhooks,
        RateLimit rateLimit,
        Demo demo,
        Ai ai,
        Radar radar) {

    public record Admin(String email, String password) {}

    public record Metrics(String username, String password) {}

    public enum SchedulerMode {
        INTERNAL,
        EXTERNAL,
        BOTH
    }

    public record Scheduler(
            SchedulerMode mode, Duration loopInterval, Duration tickBudget, int claimBatch, Duration lease) {}

    public record Workspace(int maxOrganizationsPerUser) {}

    public record Watches(
            int defaultIntervalHours,
            int minIntervalHours,
            int versionsRetained,
            int maxPerProject,
            int maxPerOrganization,
            int maxActiveSources) {}

    public record Fetch(
            boolean allowPrivateTargets,
            Duration connectTimeout,
            Duration readTimeout,
            Duration totalTimeout,
            DataSize maxCompressedBytes,
            DataSize maxDecodedBytes,
            int maxRedirects,
            int concurrency,
            Duration perHostGap,
            List<Integer> allowedPorts,
            List<String> allowedContentTypes,
            DataSize largePageBytes) {}

    public record Webhooks(Duration timeout, int maxAttempts) {}

    public record RateLimit(Limit login, Limit register, Limit preview) {}

    public record Limit(int requests, Duration window) {}

    public record Demo(boolean enabled, String webhookSecret, String userPassword) {}

    /** Change labels written by Claude. Off unless enabled, and the key only ever comes from the environment. */
    public record Ai(
            boolean enabled,
            String apiKey,
            String model,
            int maxPerRun,
            Duration runBudget,
            int lookbackDays,
            int maxAttempts) {}

    /** The public radar: a read-only workspace that watches well-known vendor pages. */
    public record Radar(boolean enabled, int intervalHours, String pages) {}
}
