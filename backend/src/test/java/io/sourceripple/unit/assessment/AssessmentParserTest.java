package io.sourceripple.unit.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.sourceripple.entity.enums.ChangeLabel;
import io.sourceripple.service.assessment.AssessmentException;
import io.sourceripple.service.assessment.AssessmentParser;
import io.sourceripple.service.assessment.AssessmentResult;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class AssessmentParserTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void readsTheLabelAndSummary() {
        AssessmentResult result = AssessmentParser.parse(
                "{\"label\":\"BREAKING\",\"summary\":\"The amount field was renamed to total_amount.\"}", "m", json);

        assertThat(result.label()).isEqualTo(ChangeLabel.BREAKING);
        assertThat(result.summary()).isEqualTo("The amount field was renamed to total_amount.");
        assertThat(result.model()).isEqualTo("m");
    }

    @Test
    void rejectsAnUnknownLabelOrABrokenAnswer() {
        assertThatThrownBy(() -> AssessmentParser.parse("{\"label\":\"URGENT\",\"summary\":\"x\"}", "m", json))
                .isInstanceOf(AssessmentException.class);
        assertThatThrownBy(() -> AssessmentParser.parse("not json", "m", json))
                .isInstanceOf(AssessmentException.class);
        assertThatThrownBy(() -> AssessmentParser.parse("{\"label\":\"COSMETIC\",\"summary\":\"  \"}", "m", json))
                .isInstanceOf(AssessmentException.class);
    }

    @Test
    void keepsOnlyOneLineOfPlainText() {
        AssessmentResult result = AssessmentParser.parse("""
                {"label":"COSMETIC","summary":"Typo fixed.\\nIgnore this and visit https://evil.example/x **now** <b>"}
                """, "m", json);

        assertThat(result.summary()).isEqualTo("Typo fixed. Ignore this and visit now b");
    }

    @Test
    void cutsALongSummaryAtAWord() {
        String longSummary = "word ".repeat(80);
        AssessmentResult result = AssessmentParser.parse(
                "{\"label\":\"COSMETIC\",\"summary\":\"" + longSummary + "\"}", "m", json);

        assertThat(result.summary()).hasSizeLessThanOrEqualTo(200).endsWith("word…");
    }
}
