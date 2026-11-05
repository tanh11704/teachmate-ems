package com.ems.teachmate.curriculum.application.query;

import java.time.Instant;
import java.util.UUID;

public record CurriculumChangeView(
    UUID id,
    String nodeType,
    UUID nodeId,
    String action,
    String nameBefore,
    String nameAfter,
    UUID parentBefore,
    UUID parentAfter,
    String parentNameBefore,
    String parentNameAfter,
    UUID actorId,
    Instant occurredAt) {}
