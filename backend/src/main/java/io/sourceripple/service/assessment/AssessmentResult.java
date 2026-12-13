package io.sourceripple.service.assessment;

import io.sourceripple.entity.enums.ChangeLabel;

public record AssessmentResult(ChangeLabel label, String summary, String model) {}
