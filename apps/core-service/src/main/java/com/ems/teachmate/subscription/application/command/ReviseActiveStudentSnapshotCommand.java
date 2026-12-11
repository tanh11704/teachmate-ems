package com.ems.teachmate.subscription.application.command;

import java.time.YearMonth;
import java.util.UUID;

public record ReviseActiveStudentSnapshotCommand(
    UUID workspaceId, YearMonth month, int expectedRevision, String reason, UUID actorId) {}
