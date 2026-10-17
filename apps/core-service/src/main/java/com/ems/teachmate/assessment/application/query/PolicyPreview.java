package com.ems.teachmate.assessment.application.query;

import com.ems.teachmate.assessment.domain.model.AssessmentPolicy;
import java.time.Instant;

public record PolicyPreview(
    AssessmentPolicy policy,
    Instant serverTime,
    Instant latestDeadline,
    boolean canStart,
    String blockedCode) {}
