package com.ems.teachmate.identity.application.query;

import com.ems.teachmate.identity.domain.model.*;
import java.time.Instant;
import java.util.*;

public record AdminTenantSummary(
    UUID id,
    String name,
    String slug,
    WorkspaceType type,
    WorkspaceStatus status,
    long activeMemberCount,
    Instant createdAt) {}
