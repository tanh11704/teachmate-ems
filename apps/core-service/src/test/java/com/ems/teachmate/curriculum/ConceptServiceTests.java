package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ems.teachmate.curriculum.application.command.CreateConceptCommand;
import com.ems.teachmate.curriculum.application.command.ReorderConceptsCommand;
import com.ems.teachmate.curriculum.application.command.UpdateConceptCommand;
import com.ems.teachmate.curriculum.application.port.out.ConceptStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.port.out.TopicStore;
import com.ems.teachmate.curriculum.application.query.ConceptView;
import com.ems.teachmate.curriculum.application.service.ConceptService;
import com.ems.teachmate.curriculum.application.service.CurriculumAccess;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ConceptServiceTests {
  private static final Instant NOW = Instant.parse("2026-10-18T07:00:00Z");
  private static final TenantContext TEACHER =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "concept-service-test");

  private final ConceptStore concepts = mock(ConceptStore.class);
  private final TopicStore topics = mock(TopicStore.class);
  private final SubjectStore subjects = mock(SubjectStore.class);
  private final RbacStore rbac = mock(RbacStore.class);
  private final ConceptService service =
      new ConceptService(
          concepts, topics, new CurriculumAccess(rbac, subjects), Clock.fixed(NOW, ZoneOffset.UTC));

  private final Subject math =
      Subject.create(TEACHER.tenantId(), "Toán", "Lớp 10", null, TEACHER.accountId(), NOW);
  private final Topic chapter = Topic.createChapter(math, "Chương 1", 0, author(), NOW);
  private final Topic lesson = Topic.createLesson(chapter, "Bài 1", 0, author(), NOW);
  private final Topic otherLesson = Topic.createLesson(chapter, "Bài 2", 1, author(), NOW);
  private final Concept first = Concept.create(lesson, "Mệnh đề", "Khái niệm", 0, author(), NOW);
  private final Concept second = Concept.create(lesson, "Phủ định", null, 2, author(), NOW);

  @BeforeEach
  void allowTeacher() {
    when(rbac.hasEffectivePermission(TEACHER.accountId(), TEACHER.tenantId(), "CONTENT_AUTHOR"))
        .thenReturn(true);
    when(subjects.findById(TEACHER, math.id())).thenReturn(Optional.of(math));
    for (Topic topic : List.of(chapter, lesson, otherLesson))
      when(topics.findById(TEACHER, topic.id())).thenReturn(Optional.of(topic));
    when(concepts.findById(TEACHER, first.id())).thenReturn(Optional.of(first));
    when(concepts.findByLesson(TEACHER, lesson.id())).thenReturn(List.of(first, second));
    when(concepts.create(eq(TEACHER), any())).thenAnswer(call -> call.getArgument(1));
    when(concepts.save(eq(TEACHER), any())).thenAnswer(call -> call.getArgument(1));
    when(concepts.saveAll(eq(TEACHER), anyList())).thenAnswer(call -> call.getArgument(1));
  }

  @Test
  void appendsConceptToTheLessonAndRejectsChaptersAsParent() {
    ConceptView created =
        service.create(new CreateConceptCommand(TEACHER, lesson.id(), "Tập hợp", " "));

    assertThat(created.lessonId()).isEqualTo(lesson.id());
    assertThat(created.subjectId()).isEqualTo(math.id());
    assertThat(created.sortOrder()).isEqualTo(3);
    assertThat(created.description()).isNull();
    assertThatThrownBy(
            () -> service.create(new CreateConceptCommand(TEACHER, chapter.id(), "Tập hợp", null)))
        .isInstanceOfSatisfying(
            InvalidCurriculumDataException.class,
            exception -> assertThat(exception.field()).isEqualTo("/topicId"));
  }

  @Test
  void updatesOnlyGivenFieldsAndMovesToTheEndOfAnotherLesson() {
    ConceptView renamed =
        service.update(
            new UpdateConceptCommand(TEACHER, first.id(), "Mệnh đề toán học", null, null));
    ConceptView cleared =
        service.update(new UpdateConceptCommand(TEACHER, first.id(), null, "", null));
    ConceptView moved =
        service.update(new UpdateConceptCommand(TEACHER, first.id(), null, null, otherLesson.id()));

    assertThat(renamed.name()).isEqualTo("Mệnh đề toán học");
    assertThat(renamed.description()).isEqualTo("Khái niệm");
    assertThat(cleared.description()).isNull();
    assertThat(moved.lessonId()).isEqualTo(otherLesson.id());
    assertThat(moved.sortOrder()).isZero();
  }

  @Test
  void reordersOnlyWithEveryConceptOfTheLessonListedOnce() {
    List<ConceptView> reordered =
        service.reorder(
            new ReorderConceptsCommand(TEACHER, lesson.id(), List.of(second.id(), first.id())));

    assertThat(reordered).extracting(ConceptView::name).containsExactly("Phủ định", "Mệnh đề");
    assertThat(reordered).extracting(ConceptView::sortOrder).containsExactly(0, 1);
    assertThatThrownBy(
            () ->
                service.reorder(
                    new ReorderConceptsCommand(TEACHER, lesson.id(), List.of(first.id()))))
        .isInstanceOfSatisfying(
            InvalidCurriculumDataException.class,
            exception -> {
              assertThat(exception.errorCode()).isEqualTo(CurriculumErrorCode.ORDER_INVALID);
              assertThat(exception.field()).isEqualTo("/conceptIds");
            });
  }

  @Test
  void guardsPermissionWorkspaceAndArchivedSubject() {
    TenantContext student = new TenantContext(TEACHER.tenantId(), UUID.randomUUID(), "student");
    assertThatThrownBy(() -> service.delete(student, first.id()))
        .isInstanceOf(CurriculumAccessDeniedException.class);
    assertThatThrownBy(() -> service.delete(TEACHER, UUID.randomUUID()))
        .isInstanceOf(CurriculumNotFoundException.class);

    service.delete(TEACHER, first.id());
    verify(concepts).delete(TEACHER, first);

    when(subjects.findById(TEACHER, math.id())).thenReturn(Optional.of(math.archive(NOW)));
    assertThatThrownBy(
            () -> service.create(new CreateConceptCommand(TEACHER, lesson.id(), "Tập hợp", null)))
        .isInstanceOf(CurriculumConflictException.class);
    verify(concepts, never()).create(any(), any());
  }

  private static UUID author() {
    return TEACHER.accountId();
  }
}
