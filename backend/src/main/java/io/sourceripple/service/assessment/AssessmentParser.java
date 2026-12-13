package io.sourceripple.service.assessment;

import io.sourceripple.entity.enums.ChangeLabel;
import java.util.Locale;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Checks the model's answer before anything is stored. The label must be one of three values and the summary is
 * reduced to one short line of plain text, so a page that steers the model can at most produce a wrong label.
 */
public final class AssessmentParser {

    static final int MAX_SUMMARY = 200;

    private static final Pattern LINK = Pattern.compile("(?i)\\b(?:https?://|www\\.)\\S+");
    private static final Pattern MARKUP = Pattern.compile("[<>`*#\\[\\]]");
    private static final Pattern SPACE = Pattern.compile("\\s+");

    private AssessmentParser() {}

    public static AssessmentResult parse(String text, String model, JsonMapper json) {
        JsonNode answer;
        try {
            answer = json.readTree(text);
        } catch (JacksonException invalid) {
            throw new AssessmentException("The answer was not JSON.", true, invalid);
        }
        if (answer == null || !answer.isObject()) {
            throw new AssessmentException("The answer was not a JSON object.", true);
        }

        return new AssessmentResult(label(answer.path("label").asString("")), summary(answer.path("summary")
                .asString("")), model);
    }

    private static ChangeLabel label(String raw) {
        try {
            return ChangeLabel.valueOf(raw.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new AssessmentException("The answer had no known label.", true);
        }
    }

    static String summary(String raw) {
        String plain = MARKUP.matcher(LINK.matcher(raw).replaceAll("")).replaceAll("");
        String line = SPACE.matcher(AssessmentPrompt.clean(plain)).replaceAll(" ").strip();
        if (line.isEmpty()) {
            throw new AssessmentException("The answer had no summary.", true);
        }
        if (line.length() <= MAX_SUMMARY) {
            return line;
        }

        int cut = line.lastIndexOf(' ', MAX_SUMMARY - 1);
        return line.substring(0, cut > MAX_SUMMARY / 2 ? cut : MAX_SUMMARY - 1).strip() + "…";
    }
}
