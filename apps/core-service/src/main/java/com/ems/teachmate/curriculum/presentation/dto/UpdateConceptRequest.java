package com.ems.teachmate.curriculum.presentation.dto;

import java.util.UUID;

/**
 * Omitted fields stay unchanged; an empty description clears it; a new {@code lessonId} moves the
 * concept to that lesson of the same subject.
 */
public record UpdateConceptRequest(String name, String description, UUID lessonId) {}
