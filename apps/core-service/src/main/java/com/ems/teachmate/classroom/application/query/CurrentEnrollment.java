package com.ems.teachmate.classroom.application.query;

import java.util.UUID;

public record CurrentEnrollment(UUID enrollmentId, UUID studentId) {}
