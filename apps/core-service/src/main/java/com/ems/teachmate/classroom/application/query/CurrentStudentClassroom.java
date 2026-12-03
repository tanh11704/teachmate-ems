package com.ems.teachmate.classroom.application.query;

import java.util.UUID;

public record CurrentStudentClassroom(
    UUID workspaceId, UUID classroomId, String name, String subject) {}
