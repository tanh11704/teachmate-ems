package com.ems.teachmate.notification.domain;

import java.time.Instant;
import java.util.UUID;

public record ModerationLockEmail(
    UUID decisionId,
    UUID recipientId,
    Instant appealDeadline,
    String correlationId,
    int attempts) {}
