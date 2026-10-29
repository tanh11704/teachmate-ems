package com.ems.teachmate.identity.application.query;

import java.time.Instant;
import java.util.UUID;

public record AccessControlChangeCursor(Instant changedAt, UUID id) {}
