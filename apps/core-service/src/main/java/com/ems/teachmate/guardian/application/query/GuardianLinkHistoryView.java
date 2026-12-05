package com.ems.teachmate.guardian.application.query;

import com.ems.teachmate.guardian.domain.model.*;
import java.time.Instant;
import java.util.UUID;

public record GuardianLinkHistoryView(
    UUID linkId,
    UUID counterpartAccountId,
    String counterpartDisplayName,
    GuardianLinkStatus status,
    Instant linkedAt,
    Instant revokedAt,
    String revokedByRole,
    String reason) {}
