package io.sourceripple.dto.change;

import io.sourceripple.entity.ChangeAssessment;
import io.sourceripple.entity.ChangeEvent;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

@Schema(name = "Summary")
public record ChangeSummaryResponse(
        UUID changeId,
        UUID sourceId,
        String canonicalUrl,
        UUID fromVersionId,
        UUID toVersionId,
        int sectionsChanged,
        Instant occurredAt,
        ChangeAssessmentResponse assessment) {

    public static ChangeSummaryResponse from(ChangeEvent change, ChangeAssessment assessment) {
        UUID fromVersionId = change.getFromVersion() == null ? null : change.getFromVersion().getId();
        UUID toVersionId = change.getToVersion() == null ? null : change.getToVersion().getId();

        return new ChangeSummaryResponse(
                change.getId(),
                change.getSource().getId(),
                change.getSource().getCanonicalUrl(),
                fromVersionId,
                toVersionId,
                change.getSectionsChanged(),
                change.getOccurredAt(),
                ChangeAssessmentResponse.from(assessment));
    }
}
