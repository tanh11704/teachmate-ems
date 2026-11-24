package com.ems.teachmate.identity.application.query;

import com.ems.teachmate.identity.domain.model.*;
import java.time.Instant;
import java.util.*;

public record PlatformAdminActionCursor(Instant occurredAt, UUID id) {}
