package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ems.teachmate.curriculum.application.command.CreateConceptCommand;
import com.ems.teachmate.curriculum.application.command.ReorderConceptsCommand;
import com.ems.teachmate.curriculum.application.command.UpdateConceptCommand;
import com.ems.teachmate.curriculum.application.port.out.ConceptStore;
import com.ems.teachmate.curriculum.application.port.out.CurriculumChangeStore;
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
import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import com.ems.teachmate.curriculum.domain.model.CurriculumChangeAction;
import com.ems.teachmate.curriculum.domain.model.CurriculumNodeType;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class ConceptServiceTests {
  private static final Instant NOW = Instant.parse("2026-10-18T07:00:00Z");
  private static final TenantContext TEACHER =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "concept-service-test");

  private final ConceptStore concepts = mock(ConceptStore.class);
  private final TopicStore topics = mock(TopicStore.class);
  private final CurriculumChangeStore changes = mock(CurriculumChangeStore.class);
  private final SubjectStore subjects = mock(SubjectStore.class);
  private final RbacStore rbac = mock(RbacStore.class);
  private final ConceptService service =
      new ConceptService(
          concepts,
          topics,
          changes,
          new CurriculumAccess(rbac, subjects),
          Clock.fixed(NOW, ZoneOffset.UTC));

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
    subjectIs(math);
    for (Topic topic : List.of(chapter, lesson, otherLesson))
      when(topics.findById(TEACHER, topic.id())).thenReturn(Optional.of(topic));
    when(concepts.findForUpdate(TEACHER, first.id())).thenReturn(Optional.of(first));
    when(concepts.findByLesson(TEACHER, lesson.id())).thenReturn(List.of(first, second));
    when(concepts.findByLessonForUpdate(TEACHER, lesson.id())).thenReturn(List.of(first, second));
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
    assertThat(created.status()).isEqualTo("ACTIVE");
    assertThatThrownBy(
            () -> service.create(new CreateConceptCommand(TEACHER, chapter.id(), "Tập hợp", null)))
        .isInstanceOfSatisfying(
            InvalidCurriculumDataException.class,
            exception -> assertThat(exception.field()).isEqualTo("/topicId"));
    CurriculumChange change = recorded(1).getFirst();
    assertThat(change.action()).isEqualTo(CurriculumChangeAction.CREATED);
    assertThat(change.nodeId()).isEqualTo(created.id());
    assertThat(change.parentAfter()).isEqualTo(lesson.id());
    assertThat(change.parentNameAfter()).isEqualTo(lesson.name());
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
    List<CurriculumChange> history = recorded(3);
    assertThat(history)
        .extracting(CurriculumChange::action)
        .containsExactly(
            CurriculumChangeAction.RENAMED,
            CurriculumChangeAction.DESCRIPTION_CHANGED,
            CurriculumChangeAction.MOVED);
    assertThat(history.getFirst().nameBefore()).isEqualTo(first.name());
    assertThat(history.getFirst().nameAfter()).isEqualTo(renamed.name());
    assertThat(history.get(1).nameAfter()).isEqualTo(first.name());
    CurriculumChange move = history.getLast();
    assertThat(move.parentBefore()).isEqualTo(lesson.id());
    assertThat(move.parentAfter()).isEqualTo(otherLesson.id());
    assertThat(move.parentNameBefore()).isEqualTo(lesson.name());
    assertThat(move.parentNameAfter()).isEqualTo(otherLesson.name());
  }

  @Test
  void logsAllThreeChangesInOneBatchAfterSavingTheUpdatedConcept() {
    service.update(
        new UpdateConceptCommand(TEACHER, first.id(), "Tên mới", "Mô tả mới", otherLesson.id()));
    List<CurriculumChange> history = recorded(1);
    assertThat(history)
        .extracting(CurriculumChange::action)
        .containsExactly(
            CurriculumChangeAction.RENAMED,
            CurriculumChangeAction.DESCRIPTION_CHANGED,
            CurriculumChangeAction.MOVED);
    assertThat(history).extracting(CurriculumChange::nameAfter).containsOnly("Tên mới");
    InOrder writes = inOrder(concepts, changes);
    writes.verify(concepts).save(eq(TEACHER), any());
    writes.verify(changes).append(eq(TEACHER), anyList());
  }

  @ParameterizedTest
  @CsvSource({",", "' Mệnh đề ',' Khái niệm '", ",''"})
  void doesNotLogUpdatesWhoseNormalizedValuesStayTheSame(String name, String description) {
    Concept existing = description != null && description.isEmpty() ? second : first;
    when(concepts.findForUpdate(TEACHER, existing.id())).thenReturn(Optional.of(existing));
    service.update(
        new UpdateConceptCommand(TEACHER, existing.id(), name, description, lesson.id()));
    verifyNoInteractions(changes);
  }

  @Test
  void archivesAndRestoresConceptWithinTheActiveSubject() {
    Concept archived = first.archive(NOW);
    assertThat(service.archive(TEACHER, first.id()).status()).isEqualTo("ARCHIVED");
    verify(concepts).save(TEACHER, archived);

    when(concepts.findForUpdate(TEACHER, first.id())).thenReturn(Optional.of(archived));
    assertThat(service.restore(TEACHER, first.id()).status()).isEqualTo("ACTIVE");
    verify(concepts).save(TEACHER, first);
    assertThat(recorded(2))
        .extracting(CurriculumChange::action)
        .containsExactly(CurriculumChangeAction.ARCHIVED, CurriculumChangeAction.RESTORED);
  }

  @Test
  void repeatedStateChangesKeepTheExistingConceptAndTimestamp() {
    service.restore(TEACHER, first.id());
    verify(concepts).save(eq(TEACHER), same(first));

    Concept archived =
        Concept.create(lesson, "Đã ẩn", null, 3, author(), NOW.minusSeconds(120))
            .archive(NOW.minusSeconds(60));
    when(concepts.findForUpdate(TEACHER, archived.id())).thenReturn(Optional.of(archived));
    assertThat(service.archive(TEACHER, archived.id()).updatedAt()).isEqualTo(archived.updatedAt());
    verify(concepts).save(eq(TEACHER), same(archived));
    verifyNoInteractions(changes);
  }

  @Test
  void checksAuthorPermissionBeforeAnyLookupForBothStateChanges() {
    when(rbac.hasEffectivePermission(TEACHER.accountId(), TEACHER.tenantId(), "CONTENT_AUTHOR"))
        .thenReturn(false);
    for (Runnable action :
        new Runnable[] {
          () -> service.archive(TEACHER, first.id()), () -> service.restore(TEACHER, first.id())
        }) {
      assertThatThrownBy(action::run).isInstanceOf(CurriculumAccessDeniedException.class);
    }
    verifyNoInteractions(concepts, subjects, topics, changes);
  }

  @Test
  void hidesConceptsFromOtherWorkspacesForBothStateChanges() {
    TenantContext other =
        new TenantContext(UUID.randomUUID(), TEACHER.accountId(), "other-workspace");
    when(rbac.hasEffectivePermission(other.accountId(), other.tenantId(), "CONTENT_AUTHOR"))
        .thenReturn(true);
    when(subjects.findForUpdateByConcept(other, first.id())).thenReturn(Optional.empty());
    for (Runnable action :
        new Runnable[] {
          () -> service.archive(other, first.id()), () -> service.restore(other, first.id())
        }) {
      assertThatThrownBy(action::run).isInstanceOf(CurriculumNotFoundException.class);
    }
    verifyNoInteractions(concepts, topics, changes);
  }

  @Test
  void locksTheSubjectBeforeReadingAnyNode() {
    service.create(new CreateConceptCommand(TEACHER, lesson.id(), "Tập hợp", null));
    InOrder creating = inOrder(subjects, topics);
    creating.verify(subjects).findForUpdateByTopic(TEACHER, lesson.id());
    creating.verify(topics).findById(TEACHER, lesson.id());

    service.update(new UpdateConceptCommand(TEACHER, first.id(), "Tên mới", null, null));
    service.archive(TEACHER, first.id());
    service.restore(TEACHER, first.id());
    service.delete(TEACHER, first.id());
    InOrder writing = inOrder(subjects, concepts);
    for (int call = 0; call < 4; call++) {
      writing.verify(subjects).findForUpdateByConcept(TEACHER, first.id());
      writing.verify(concepts).findForUpdate(TEACHER, first.id());
    }

    service.reorder(
        new ReorderConceptsCommand(TEACHER, lesson.id(), List.of(first.id(), second.id())));
    InOrder reordering = inOrder(subjects, concepts);
    reordering.verify(subjects, times(2)).findForUpdateByTopic(TEACHER, lesson.id());
    reordering.verify(concepts).findByLessonForUpdate(TEACHER, lesson.id());
  }

  @Test
  void archivedSubjectBlocksBothStateChangesIncludingAnActiveRestore() {
    subjectIs(math.archive(NOW));
    assertConflict(
        () -> service.archive(TEACHER, first.id()), CurriculumErrorCode.SUBJECT_ARCHIVED);
    assertConflict(
        () -> service.restore(TEACHER, first.id()), CurriculumErrorCode.SUBJECT_ARCHIVED);
    verify(concepts, never()).save(any(), any());
    verifyNoInteractions(changes);
  }

  @Test
  void propagatesTheDuplicateNameErrorWhenRestoringAConcept() {
    Concept archived = first.archive(NOW);
    when(concepts.findForUpdate(TEACHER, first.id())).thenReturn(Optional.of(archived));
    when(concepts.save(TEACHER, first))
        .thenThrow(new InvalidCurriculumDataException(CurriculumErrorCode.NAME_DUPLICATE, "/name"));
    assertThatThrownBy(() -> service.restore(TEACHER, first.id()))
        .isInstanceOfSatisfying(
            InvalidCurriculumDataException.class,
            exception ->
                assertThat(exception.errorCode()).isEqualTo(CurriculumErrorCode.NAME_DUPLICATE));
    verifyNoInteractions(changes);
  }

  @Test
  void rejectsEveryUpdateOfAnArchivedConceptBeforeSavingOrLookingUpTheTargetLesson() {
    when(concepts.findForUpdate(TEACHER, first.id())).thenReturn(Optional.of(first.archive(NOW)));
    for (UpdateConceptCommand command :
        List.of(
            new UpdateConceptCommand(TEACHER, first.id(), "Tên mới", null, null),
            new UpdateConceptCommand(TEACHER, first.id(), null, "Mô tả mới", null),
            new UpdateConceptCommand(TEACHER, first.id(), null, null, otherLesson.id()),
            new UpdateConceptCommand(TEACHER, first.id(), null, null, null),
            new UpdateConceptCommand(TEACHER, first.id(), null, null, lesson.id()))) {
      assertConflict(() -> service.update(command), CurriculumErrorCode.CONCEPT_ARCHIVED);
    }
    verifyNoInteractions(topics, changes);
    verify(concepts, never()).save(any(), any());
  }

  @Test
  void reordersOnlyWithEveryConceptOfTheLessonListedOnce() {
    when(concepts.findByLessonForUpdate(TEACHER, lesson.id()))
        .thenReturn(List.of(first.archive(NOW), second));
    List<ConceptView> reordered =
        service.reorder(
            new ReorderConceptsCommand(TEACHER, lesson.id(), List.of(second.id(), first.id())));

    assertThat(reordered).extracting(ConceptView::name).containsExactly("Phủ định", "Mệnh đề");
    assertThat(reordered).extracting(ConceptView::sortOrder).containsExactly(0, 1);
    assertThat(reordered).extracting(ConceptView::status).containsExactly("ACTIVE", "ARCHIVED");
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
    CurriculumChange change = recorded(1).getFirst();
    assertThat(change.action()).isEqualTo(CurriculumChangeAction.REORDERED);
    assertThat(change.nodeType()).isEqualTo(CurriculumNodeType.LESSON);
    assertThat(change.nodeId()).isEqualTo(lesson.id());
  }

  @Test
  void rejectsReorderingConceptsOfAChapterEvenWhenTheListIsEmpty() {
    for (List<UUID> ids : List.of(List.<UUID>of(), List.of(first.id()))) {
      assertThatThrownBy(
              () -> service.reorder(new ReorderConceptsCommand(TEACHER, chapter.id(), ids)))
          .isInstanceOfSatisfying(
              InvalidCurriculumDataException.class,
              exception -> {
                assertThat(exception.errorCode()).isEqualTo(CurriculumErrorCode.INVALID_PARENT);
                assertThat(exception.field()).isEqualTo("/topicId");
              });
    }

    verify(concepts, never()).findByLessonForUpdate(any(), any());
    verify(concepts, never()).saveAll(any(), anyList());
    verifyNoInteractions(changes);
  }

  @Test
  void doesNotLogUnchangedOrEmptyReordersIncludingArchivedConceptsAndSortOrderGaps() {
    when(concepts.findByLessonForUpdate(TEACHER, lesson.id()))
        .thenReturn(List.of(first.archive(NOW), second));
    service.reorder(
        new ReorderConceptsCommand(TEACHER, lesson.id(), List.of(first.id(), second.id())));
    when(concepts.findByLessonForUpdate(TEACHER, lesson.id())).thenReturn(List.of());
    service.reorder(new ReorderConceptsCommand(TEACHER, lesson.id(), List.of()));
    verifyNoInteractions(changes);
  }

  @Test
  void doesNotLogWhenSavingTheUpdatedConceptFails() {
    InvalidCurriculumDataException duplicate =
        new InvalidCurriculumDataException(CurriculumErrorCode.NAME_DUPLICATE, "/name");
    when(concepts.save(eq(TEACHER), any())).thenThrow(duplicate);
    assertThatThrownBy(
            () ->
                service.update(
                    new UpdateConceptCommand(
                        TEACHER, first.id(), "Trùng", "Mô tả mới", otherLesson.id())))
        .isSameAs(duplicate);
    verifyNoInteractions(changes);
  }

  @Test
  void guardsPermissionWorkspaceAndArchivedSubject() {
    TenantContext student = new TenantContext(TEACHER.tenantId(), UUID.randomUUID(), "student");
    assertThatThrownBy(() -> service.delete(student, first.id()))
        .isInstanceOf(CurriculumAccessDeniedException.class);
    assertThatThrownBy(() -> service.delete(TEACHER, UUID.randomUUID()))
        .isInstanceOf(CurriculumNotFoundException.class);
    verifyNoInteractions(changes);

    service.delete(TEACHER, first.id());
    verify(concepts).delete(TEACHER, first);
    CurriculumChange deleted = recorded(1).getFirst();
    assertThat(deleted.action()).isEqualTo(CurriculumChangeAction.DELETED);
    assertThat(deleted.nameBefore()).isEqualTo(first.name());
    assertThat(deleted.parentBefore()).isEqualTo(lesson.id());
    assertThat(deleted.parentNameBefore()).isEqualTo(lesson.name());

    subjectIs(math.archive(NOW));
    assertThatThrownBy(
            () -> service.create(new CreateConceptCommand(TEACHER, lesson.id(), "Tập hợp", null)))
        .isInstanceOf(CurriculumConflictException.class);
    verify(concepts, never()).create(any(), any());
    recorded(1);
  }

  private void subjectIs(Subject subject) {
    when(subjects.findForUpdateByTopic(eq(TEACHER), any())).thenReturn(Optional.of(subject));
    when(subjects.findForUpdateByConcept(eq(TEACHER), any())).thenReturn(Optional.of(subject));
  }

  private List<CurriculumChange> recorded(int batches) {
    ArgumentCaptor<List<CurriculumChange>> captured = ArgumentCaptor.captor();
    verify(changes, times(batches)).append(eq(TEACHER), captured.capture());
    List<CurriculumChange> history =
        captured.getAllValues().stream().flatMap(List::stream).toList();
    assertThat(history)
        .allSatisfy(
            change -> {
              assertThat(change.workspaceId()).isEqualTo(TEACHER.tenantId());
              assertThat(change.subjectId()).isEqualTo(math.id());
              assertThat(change.actorId()).isEqualTo(TEACHER.accountId());
              assertThat(change.occurredAt()).isEqualTo(NOW);
              if (change.action() != CurriculumChangeAction.REORDERED)
                assertThat(change.nodeType()).isEqualTo(CurriculumNodeType.CONCEPT);
            });
    return history;
  }

  private static void assertConflict(Runnable action, CurriculumErrorCode code) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            CurriculumConflictException.class,
            exception -> assertThat(exception.errorCode()).isEqualTo(code));
  }

  private static UUID author() {
    return TEACHER.accountId();
  }
}
