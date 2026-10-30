package com.ems.teachmate.curriculum.domain.model;

public enum CurriculumNodeType {
  SUBJECT,
  CHAPTER,
  LESSON,
  CONCEPT;

  public static CurriculumNodeType of(Topic topic) {
    return switch (topic.kind()) {
      case CHAPTER -> CHAPTER;
      case LESSON -> LESSON;
    };
  }
}
