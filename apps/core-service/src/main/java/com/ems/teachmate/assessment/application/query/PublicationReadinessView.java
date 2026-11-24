package com.ems.teachmate.assessment.application.query;

import com.ems.teachmate.assessment.domain.model.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

public record PublicationReadinessView(
    UUID assessmentId,
    int policyVersion,
    int itemsVersion,
    int itemCount,
    BigDecimal totalPoints,
    Instant serverTime,
    PolicyAvailability availabilityStatus,
    Instant opensAt,
    Instant closesAt,
    List<PublicationBlocker> blockers,
    List<PolicyWarning> warnings,
    AssessmentPublication latestPublication,
    boolean hasUnpublishedChanges) {}
