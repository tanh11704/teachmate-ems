package com.ems.teachmate.classroom.application.query;

import java.time.Instant;
import java.util.UUID;

public record ClassroomJoinSummary(
    UUID classroomId, Integer capacity, Instant joinCodeExpiresAt, long activeEnrollmentCount) {}
