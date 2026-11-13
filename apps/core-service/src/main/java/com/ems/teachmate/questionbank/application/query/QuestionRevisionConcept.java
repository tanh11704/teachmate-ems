package com.ems.teachmate.questionbank.application.query;

import java.util.UUID;

/** Concept identity and labels captured with an immutable question revision. */
public record QuestionRevisionConcept(
    UUID conceptId,
    boolean primary,
    String name,
    String subjectName,
    String chapterName,
    String lessonName,
    String source) {}
