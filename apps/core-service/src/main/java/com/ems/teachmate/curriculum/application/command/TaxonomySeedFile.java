package com.ems.teachmate.curriculum.application.command;

import java.util.List;

public record TaxonomySeedFile(
    int seedVersion, String source, String author, Subject subject, List<Chapter> chapters) {
  public record Subject(String key, String name, String gradeLevel, String framework) {}

  public record Chapter(String key, String name, List<Lesson> lessons) {}

  public record Lesson(String key, String name, List<Concept> concepts) {}

  public record Concept(String key, String name) {}
}
