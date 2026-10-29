package com.ems.teachmate.identity.application.query;

import com.ems.teachmate.identity.domain.model.AccessControlChangeType;
import com.ems.teachmate.identity.domain.model.AccessControlSnapshot;
import java.time.Instant;
import java.util.UUID;

public record AccessControlChangeView(
    UUID id,
    AccessControlChangeType changeType,
    UUID actorAccountId,
    String actorEmail,
    String roleCode,
    UUID targetAccountId,
    String targetEmail,
    UUID workspaceId,
    String workspaceName,
    AccessControlSnapshot previousValue,
    AccessControlSnapshot newValue,
    Instant changedAt) {}
