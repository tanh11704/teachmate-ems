package com.ems.teachmate.classroom.application.command;

import java.util.UUID;

public record CreateClassroomCommand(
    UUID accountId, UUID workspaceId, String name, String subject, String gradeLevel) {}
