package io.sourceripple.entity;

import io.sourceripple.entity.enums.AssessmentStatus;
import io.sourceripple.entity.enums.ChangeLabel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** The label and one-line summary a language model wrote for one change event. */
@Entity
@Table(name = "change_assessments")
public class ChangeAssessment {

    @Id
    @Column(name = "change_event_id")
    private UUID changeEventId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AssessmentStatus status;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private ChangeLabel label;

    @Column(length = 200)
    private String summary;

    @Column(length = 100)
    private String model;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "claimed_until")
    private Instant claimedUntil;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ChangeAssessment() {}

    /** Takes the change for one attempt, until {@code leaseUntil}. */
    public void claim(Instant leaseUntil, Instant now) {
        attempts++;
        claimedUntil = leaseUntil;
        updatedAt = now;
    }

    /** True while this attempt still holds the lease taken by {@link #claim}. */
    public boolean holdsLease(int attempt) {
        return status == AssessmentStatus.PENDING && attempts == attempt;
    }

    public void complete(ChangeLabel label, String summary, String model, Instant now) {
        this.status = AssessmentStatus.DONE;
        this.label = label;
        this.summary = summary;
        this.model = model;
        this.claimedUntil = null;
        this.updatedAt = now;
    }

    /** Hands back a lease that was never used, without counting it as an attempt. */
    public void release(Instant now) {
        attempts = Math.max(0, attempts - 1);
        claimedUntil = null;
        updatedAt = now;
    }

    /** Gives the attempt back to retry at {@code retryAt}, or gives up once every attempt is used. */
    public void fail(int maxAttempts, Instant retryAt, Instant now) {
        this.status = attempts >= maxAttempts ? AssessmentStatus.FAILED : AssessmentStatus.PENDING;
        this.claimedUntil = status == AssessmentStatus.PENDING ? retryAt : null;
        this.updatedAt = now;
    }

    public UUID getChangeEventId() {
        return changeEventId;
    }

    public AssessmentStatus getStatus() {
        return status;
    }

    public ChangeLabel getLabel() {
        return label;
    }

    public String getSummary() {
        return summary;
    }

    public String getModel() {
        return model;
    }

    public int getAttempts() {
        return attempts;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
