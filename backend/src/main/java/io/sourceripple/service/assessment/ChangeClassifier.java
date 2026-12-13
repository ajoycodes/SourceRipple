package io.sourceripple.service.assessment;

/** Labels one documentation change. Implementations must treat every string in the input as untrusted data. */
public interface ChangeClassifier {

    AssessmentResult assess(AssessmentInput input);
}
