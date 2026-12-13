package io.sourceripple.service.assessment;

import io.micrometer.core.instrument.MeterRegistry;
import io.sourceripple.config.SourceRippleProperties;
import io.sourceripple.entity.ChangeAssessment;
import io.sourceripple.entity.ChangeEvent;
import io.sourceripple.repository.ChangeAssessmentRepository;
import io.sourceripple.repository.ChangeEventRepository;
import io.sourceripple.repository.ChangeEventSectionRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Labels new changes after each scheduler run. Model calls happen outside any database transaction, each change
 * is leased first so two schedulers never label it twice, and a failure only leaves the change unlabelled.
 */
@Service
public class ChangeAssessmentService {

    private static final Logger log = LoggerFactory.getLogger(ChangeAssessmentService.class);
    private static final Duration RETRY_STEP = Duration.ofMinutes(15);

    private final ChangeAssessmentRepository assessments;
    private final ChangeEventRepository changes;
    private final ChangeEventSectionRepository sections;
    private final ObjectProvider<ChangeClassifier> classifier;
    private final TransactionTemplate writes;
    private final TransactionTemplate reads;
    private final MeterRegistry meters;
    private final Clock clock;
    private final SourceRippleProperties.Ai settings;

    public ChangeAssessmentService(
            ChangeAssessmentRepository assessments,
            ChangeEventRepository changes,
            ChangeEventSectionRepository sections,
            ObjectProvider<ChangeClassifier> classifier,
            PlatformTransactionManager transactions,
            MeterRegistry meters,
            Clock clock,
            SourceRippleProperties properties) {
        this.assessments = assessments;
        this.changes = changes;
        this.sections = sections;
        this.classifier = classifier;
        this.writes = new TransactionTemplate(transactions);
        this.reads = new TransactionTemplate(transactions);
        this.reads.setReadOnly(true);
        this.meters = meters;
        this.clock = clock;
        this.settings = properties.ai();
    }

    /** Labels as many pending changes as the run budget allows and returns how many were labelled. */
    public int labelPending() {
        ChangeClassifier model = classifier.getIfAvailable();
        if (model == null || settings == null || !settings.enabled()) {
            return 0;
        }

        long deadline = System.nanoTime() + settings.runBudget().toNanos();
        List<Claim> claims;
        try {
            claims = writes.execute(status -> claim());
        } catch (RuntimeException failure) {
            log.warn("Could not claim changes to label ({})", failure.getClass().getSimpleName());
            return 0;
        }

        int labelled = 0;
        int index = 0;
        for (; index < claims.size() && deadline - System.nanoTime() > 0; index++) {
            labelled += label(model, claims.get(index)) ? 1 : 0;
        }
        for (; index < claims.size(); index++) {
            Claim unstarted = claims.get(index);
            writes.executeWithoutResult(status -> release(unstarted));
        }
        return labelled;
    }

    private List<Claim> claim() {
        Instant now = now();
        assessments.queueMissing(now.minus(Duration.ofDays(settings.lookbackDays())), now);
        Instant leaseUntil = now.plus(settings.runBudget()).plus(Duration.ofMinutes(2));

        return assessments.lockClaimable(now, settings.maxAttempts(), settings.maxPerRun()).stream()
                .map(row -> {
                    row.claim(leaseUntil, now);
                    return new Claim(row.getChangeEventId(), row.getAttempts());
                })
                .toList();
    }

    private boolean label(ChangeClassifier model, Claim claim) {
        AssessmentInput input = reads.execute(status -> input(claim.changeEventId()));
        if (input == null) {
            return false;
        }

        try {
            AssessmentResult result = model.assess(input);
            writes.executeWithoutResult(status -> {
                ChangeAssessment row = assessments.lockById(claim.changeEventId());
                if (row != null && row.holdsLease(claim.attempt())) {
                    row.complete(result.label(), result.summary(), result.model(), now());
                }
            });
            count("labelled");
            return true;
        } catch (AssessmentException failed) {
            fail(claim, failed.retryable());
            log.info("Change {} was not labelled: {}", claim.changeEventId(), failed.getMessage());
        } catch (RuntimeException failed) {
            fail(claim, true);
            log.warn("Change {} was not labelled ({})", claim.changeEventId(), failed.getClass().getSimpleName());
        }
        return false;
    }

    private AssessmentInput input(UUID changeEventId) {
        ChangeEvent change = changes.findById(changeEventId).orElse(null);
        if (change == null) {
            return null;
        }

        List<AssessmentInput.Section> changed = sections.findByChangeEventIdOrderBySectionKeyAsc(changeEventId)
                .stream()
                .map(section -> new AssessmentInput.Section(section.getTitle(), section.getChangeType(),
                        section.getOldText(), section.getNewText(), section.getDiffOps()))
                .toList();
        return new AssessmentInput(change.getSource().getCanonicalUrl(), changed);
    }

    private void fail(Claim claim, boolean retryable) {
        writes.executeWithoutResult(status -> {
            ChangeAssessment row = assessments.lockById(claim.changeEventId());
            if (row != null && row.holdsLease(claim.attempt())) {
                Instant now = now();
                int giveUpAt = retryable ? settings.maxAttempts() : row.getAttempts();
                row.fail(giveUpAt, now.plus(RETRY_STEP.multipliedBy(row.getAttempts())), now);
            }
        });
        count(retryable ? "retry" : "failed");
    }

    private void release(Claim claim) {
        ChangeAssessment row = assessments.lockById(claim.changeEventId());
        if (row != null && row.holdsLease(claim.attempt())) {
            row.release(now());
        }
    }

    private void count(String outcome) {
        meters.counter("sourceripple.change.assessments", "outcome", outcome).increment();
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private record Claim(UUID changeEventId, int attempt) {}
}
