package io.sourceripple.service.assessment;

import io.sourceripple.entity.ChangeEventSection.DiffOp;
import io.sourceripple.entity.enums.ChangeType;
import java.util.List;

/** The changed sections of one page, as stored by change detection. All text here came from the web. */
public record AssessmentInput(String pageUrl, List<Section> sections) {

    public AssessmentInput {
        sections = List.copyOf(sections);
    }

    public record Section(String title, ChangeType changeType, String oldText, String newText, List<DiffOp> diffOps) {

        public Section {
            diffOps = diffOps == null ? List.of() : List.copyOf(diffOps);
        }
    }
}
