package com.ems.teachmate.questionbank.application.query;

/** Curriculum labels of a mapped concept as its owner currently publishes them. */
public record QuestionConceptLabel(
    String name,
    String subjectName,
    String chapterName,
    String lessonName,
    boolean platform,
    boolean selectable) {}
