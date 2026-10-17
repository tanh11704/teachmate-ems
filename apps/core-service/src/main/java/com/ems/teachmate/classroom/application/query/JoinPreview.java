package com.ems.teachmate.classroom.application.query;

import java.util.UUID;

public record JoinPreview(UUID classroomId, String name, String subject, String gradeLevel) {}
