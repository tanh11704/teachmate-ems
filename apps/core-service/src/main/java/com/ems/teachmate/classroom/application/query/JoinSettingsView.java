package com.ems.teachmate.classroom.application.query;

import java.time.Instant;
import java.util.UUID;

public record JoinSettingsView(
    UUID classroomId, String joinCode, Integer capacity, Instant joinCodeExpiresAt) {}
