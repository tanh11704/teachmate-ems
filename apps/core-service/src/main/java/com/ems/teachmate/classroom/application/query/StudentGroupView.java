package com.ems.teachmate.classroom.application.query;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record StudentGroupView(
    UUID id,
    UUID classroomId,
    String name,
    long memberCount,
    Instant createdAt,
    Instant updatedAt,
    List<StudentGroupMemberView> members) {}
