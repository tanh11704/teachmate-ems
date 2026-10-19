package com.ems.teachmate.curriculum.application.query;

import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.Topic;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** The whole hierarchy of one subject: subject -> chapters -> lessons -> concepts. */
public record SubjectTreeView(SubjectView subject, List<Chapter> chapters) {
  public record Chapter(UUID id, String name, int sortOrder, List<Lesson> lessons) {}

  public record Lesson(UUID id, String name, int sortOrder, List<ConceptView> concepts) {}

  /**
   * Inputs come sorted per level, and grouping keeps encounter order, so no re-sorting is needed.
   */
  public static SubjectTreeView of(Subject subject, List<Topic> topics, List<Concept> concepts) {
    Map<UUID, List<ConceptView>> conceptsByLesson =
        concepts.stream()
            .collect(
                Collectors.groupingBy(
                    Concept::topicId, Collectors.mapping(ConceptView::from, Collectors.toList())));
    Map<UUID, List<Lesson>> lessonsByChapter =
        topics.stream()
            .filter(Topic::isLesson)
            .collect(
                Collectors.groupingBy(
                    Topic::parentId,
                    Collectors.mapping(
                        lesson ->
                            new Lesson(
                                lesson.id(),
                                lesson.name(),
                                lesson.sortOrder(),
                                conceptsByLesson.getOrDefault(lesson.id(), List.of())),
                        Collectors.toList())));
    List<Chapter> chapters =
        topics.stream()
            .filter(topic -> !topic.isLesson())
            .map(
                chapter ->
                    new Chapter(
                        chapter.id(),
                        chapter.name(),
                        chapter.sortOrder(),
                        lessonsByChapter.getOrDefault(chapter.id(), List.of())))
            .toList();
    return new SubjectTreeView(SubjectView.from(subject), chapters);
  }
}
