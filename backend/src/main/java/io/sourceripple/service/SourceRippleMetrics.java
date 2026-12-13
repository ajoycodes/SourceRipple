package io.sourceripple.service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

@Component
public class SourceRippleMetrics {

    private static final List<String> MONITOR_OUTCOMES = List.of(
            "BASELINE", "UNCHANGED", "NOT_MODIFIED", "CHANGED", "FAILED_RETRYABLE", "FAILED_PERMANENT", "BLOCKED");
    private static final List<String> MONITOR_TRIGGERS = List.of("BASELINE", "SCHEDULED", "MANUAL", "TICK");
    private static final List<String> IMPACT_CONFIDENCES = List.of("MATCHED", "UNCERTAIN");
    private static final List<String> IMPACT_REVIEW_STATUSES = List.of("NEW", "INVESTIGATING", "RESOLVED", "DISMISSED");
    private static final List<String> WEBHOOK_RESULTS = List.of("DELIVERED", "RETRYING", "FAILED");

    private final Map<CheckKey, Counter> monitorChecks;
    private final Map<String, Counter> impactsCreated;
    private final Map<String, Counter> impactReviews;
    private final Map<String, Counter> webhookDeliveries;
    private final Timer fetchDuration;
    private final Counter changesDetected;
    private final Timer webhookDeliveryDuration;
    private final Timer schedulerTickDuration;
    private final Map<String, Timer> checkDurations;

    private final AtomicLong sourcesDue = new AtomicLong(0);
    private final AtomicLong sourcesFailing = new AtomicLong(0);
    private final AtomicLong watchesActive = new AtomicLong(0);

    public SourceRippleMetrics(MeterRegistry registry) {
        this.monitorChecks = registerCheckCounters(registry);
        // Prometheus reserves a trailing "_created", so a ".created" name would be exported without it anyway.
        this.impactsCreated = registerCounters(
                registry, "sourceripple.impacts", "confidence", "Impact records created", IMPACT_CONFIDENCES);
        this.impactReviews = registerCounters(
                registry,
                "sourceripple.impact.reviews",
                "status",
                "Impact review decisions",
                IMPACT_REVIEW_STATUSES);
        this.webhookDeliveries = registerCounters(
                registry, "sourceripple.webhook.deliveries", "result", "Webhook delivery attempts", WEBHOOK_RESULTS);

        this.fetchDuration = Timer.builder("sourceripple.fetch.duration")
                .description("Time to fetch and decode a remote page")
                .publishPercentileHistogram()
                .register(registry);

        this.changesDetected = Counter.builder("sourceripple.changes.detected")
                .description("Sections that changed between two fetches")
                .register(registry);

        this.webhookDeliveryDuration = Timer.builder("sourceripple.webhook.delivery.duration")
                .description("End-to-end time for one webhook delivery attempt")
                .publishPercentileHistogram()
                .register(registry);

        this.schedulerTickDuration = Timer.builder("sourceripple.scheduler.tick.duration")
                .description("Time for one scheduler loop tick")
                .publishPercentileHistogram()
                .register(registry);

        // One check is the fetch, parsing, the diff and saving the result, so this is what a source costs.
        this.checkDurations = new HashMap<>();
        for (String purpose : List.of("BASELINE", "SCHEDULED", "MANUAL")) {
            checkDurations.put(purpose, Timer.builder("sourceripple.check.duration")
                    .description("Time for one whole check of a source")
                    .tag("purpose", purpose.toLowerCase(Locale.ROOT))
                    .publishPercentileHistogram()
                    .register(registry));
        }

        Gauge.builder("sourceripple.sources.due", sourcesDue, AtomicLong::get)
                .description("Sources whose next check is now overdue")
                .register(registry);

        Gauge.builder("sourceripple.sources.failing", sourcesFailing, AtomicLong::get)
                .description("Sources that failed their last fetch")
                .register(registry);

        Gauge.builder("sourceripple.watches.active", watchesActive, AtomicLong::get)
                .description("Active watches across all sources")
                .register(registry);
    }

    public void recordMonitorCheck(String outcome, String trigger) {
        CheckKey key = new CheckKey(normalize(outcome, "outcome"), normalize(trigger, "trigger"));
        Counter counter = monitorChecks.get(key);
        if (counter == null) {
            throw new IllegalArgumentException("Unknown monitor check outcome/trigger: " + outcome + "/" + trigger);
        }

        counter.increment();
    }

    public Timer fetchDuration() {
        return fetchDuration;
    }

    public void recordCheckDuration(String purpose, long nanos) {
        Timer timer = checkDurations.get(purpose);
        if (timer != null) {
            timer.record(nanos, TimeUnit.NANOSECONDS);
        }
    }

    public void recordChangesDetected(int count) {
        changesDetected.increment(count);
    }

    public void recordImpactCreated(String confidence) {
        incrementTagged(impactsCreated, confidence, "confidence");
    }

    public void recordImpactReview(String status) {
        incrementTagged(impactReviews, status, "status");
    }

    public void recordWebhookDelivery(String result) {
        incrementTagged(webhookDeliveries, result, "result");
    }

    public Timer webhookDeliveryDuration() {
        return webhookDeliveryDuration;
    }

    public Timer schedulerTickDuration() {
        return schedulerTickDuration;
    }

    public void setSourcesDue(long count) {
        sourcesDue.set(count);
    }

    public void setSourcesFailing(long count) {
        sourcesFailing.set(count);
    }

    public void setWatchesActive(long count) {
        watchesActive.set(count);
    }

    private static Map<CheckKey, Counter> registerCheckCounters(MeterRegistry registry) {
        Map<CheckKey, Counter> counters = new HashMap<>();

        for (String outcome : MONITOR_OUTCOMES) {
            for (String trigger : MONITOR_TRIGGERS) {
                Counter counter = Counter.builder("sourceripple.monitor.checks")
                        .tag("outcome", outcome)
                        .tag("trigger", trigger)
                        .description("Monitor checks completed")
                        .register(registry);
                counters.put(new CheckKey(outcome, trigger), counter);
            }
        }

        return Map.copyOf(counters);
    }

    private static Map<String, Counter> registerCounters(
            MeterRegistry registry, String name, String tagKey, String description, List<String> values) {
        Map<String, Counter> counters = new HashMap<>();

        for (String value : values) {
            Counter counter = Counter.builder(name)
                    .tag(tagKey, value)
                    .description(description)
                    .register(registry);
            counters.put(value, counter);
        }

        return Map.copyOf(counters);
    }

    private static void incrementTagged(Map<String, Counter> counters, String rawValue, String label) {
        String key = normalize(rawValue, label);
        Counter counter = counters.get(key);
        if (counter == null) {
            throw new IllegalArgumentException("Unknown " + label + ": " + rawValue);
        }

        counter.increment();
    }

    private static String normalize(String rawValue, String label) {
        if (rawValue == null || rawValue.isBlank()) {
            throw new IllegalArgumentException("Missing " + label);
        }

        return rawValue.trim().toUpperCase(Locale.ROOT);
    }

    private record CheckKey(String outcome, String trigger) {}
}
