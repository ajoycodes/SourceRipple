package io.sourceripple.service.assessment;

/** A label could not be produced. {@code retryable} is false when another attempt would fail the same way. */
public class AssessmentException extends RuntimeException {

    private final boolean retryable;

    public AssessmentException(String message, boolean retryable) {
        super(message);
        this.retryable = retryable;
    }

    public AssessmentException(String message, boolean retryable, Throwable cause) {
        super(message, cause);
        this.retryable = retryable;
    }

    public boolean retryable() {
        return retryable;
    }
}
