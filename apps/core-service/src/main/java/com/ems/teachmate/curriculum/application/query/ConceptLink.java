package com.ems.teachmate.curriculum.application.query;

import java.util.UUID;

public record ConceptLink(UUID id, String name, String status, UUID lessonId, String lessonName) {}
