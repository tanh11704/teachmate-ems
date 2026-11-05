package com.ems.teachmate.curriculum.presentation.dto;

import java.util.List;
import java.util.UUID;

/** Lists every concept of the lesson exactly once, in the new display order. */
public record ReorderConceptsRequest(List<UUID> conceptIds) {}
