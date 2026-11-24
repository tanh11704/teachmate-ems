package com.ems.teachmate.curriculum.application.query;

import java.util.UUID;

public record ConceptReference(
    UUID conceptId,
    String name,
    String subjectName,
    String chapterName,
    String lessonName,
    ConceptReferenceSource source,
    boolean selectable) {}
