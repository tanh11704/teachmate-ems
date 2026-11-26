package com.ems.teachmate.classroom.domain.model;

import java.time.Instant;
import java.util.UUID;

public record StudentGroupMember(UUID enrollmentId, UUID studentId, Instant addedAt) {}
