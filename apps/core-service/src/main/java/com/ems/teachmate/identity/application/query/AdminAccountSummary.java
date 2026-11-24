package com.ems.teachmate.identity.application.query;

import com.ems.teachmate.identity.domain.model.*;
import java.time.Instant;
import java.util.*;

public record AdminAccountSummary(
    UUID id,
    String email,
    String displayName,
    AccountStatus status,
    Instant createdAt,
    long activeWorkspaceCount) {}
