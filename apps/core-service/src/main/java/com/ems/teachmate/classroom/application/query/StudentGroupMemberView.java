package com.ems.teachmate.classroom.application.query;

import java.time.Instant;
import java.util.UUID;

public record StudentGroupMemberView(
    UUID enrollmentId,
    UUID studentId,
    String studentDisplayName,
    String studentMaskedEmail,
    String studentEmail,
    String enrollmentStatus,
    Instant addedAt) {}
