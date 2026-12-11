package com.ems.teachmate.curriculum.application.query;

import java.util.UUID;

public record ConceptSearchResult(
    UUID id,
    UUID subjectId,
    UUID chapterId,
    String chapterName,
    UUID lessonId,
    String lessonName,
    String name,
    String description,
    String status) {}
