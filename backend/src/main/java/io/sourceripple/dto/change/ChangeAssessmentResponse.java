package io.sourceripple.dto.change;

import io.sourceripple.entity.ChangeAssessment;
import io.sourceripple.entity.enums.AssessmentStatus;
import io.sourceripple.entity.enums.ChangeLabel;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** A label and summary a language model wrote from the changed text. Advisory only: the diff is the record. */
@Schema(name = "ChangeAssessment")
public record ChangeAssessmentResponse(ChangeLabel label, String summary, String model, Instant assessedAt) {

    public static ChangeAssessmentResponse from(ChangeAssessment assessment) {
        if (assessment == null || assessment.getStatus() != AssessmentStatus.DONE) {
            return null;
        }

        return new ChangeAssessmentResponse(
                assessment.getLabel(), assessment.getSummary(), assessment.getModel(), assessment.getUpdatedAt());
    }
}
