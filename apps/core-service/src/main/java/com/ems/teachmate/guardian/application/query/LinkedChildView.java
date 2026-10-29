package com.ems.teachmate.guardian.application.query;

import com.ems.teachmate.guardian.domain.model.*;
import java.time.Instant;
import java.util.UUID;

public record LinkedChildView(
    UUID linkId, UUID studentId, String studentDisplayName, Instant linkedAt) {}
