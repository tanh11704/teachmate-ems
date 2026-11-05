package com.ems.teachmate.classroom.domain.model;

import java.util.UUID;

public record EnrollmentScope(UUID workspaceId, Enrollment enrollment) {}
