package com.ems.teachmate.assessment.application.query;

import com.ems.teachmate.assessment.domain.model.AssessmentPolicy;
import com.ems.teachmate.assessment.domain.model.PolicyAvailability;
import com.ems.teachmate.assessment.domain.model.PolicyWarning;
import java.time.Instant;
import java.util.List;

public record PolicyPreview(
    AssessmentPolicy policy,
    Instant serverTime,
    PolicyAvailability availabilityStatus,
    boolean canStartNow,
    Instant hypotheticalStartAt,
    Instant hypotheticalDeadlineAt,
    Instant latestFullDurationStartAt,
    List<PolicyWarning> warnings) {}
