package com.ems.teachmate.assessment.domain.model;

import java.time.Instant;

public record FeedbackFacts(Instant finalSubmittedAt, Instant gradedAt, Instant releasedAt) {}
