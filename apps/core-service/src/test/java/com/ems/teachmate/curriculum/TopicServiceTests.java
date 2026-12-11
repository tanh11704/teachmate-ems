package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ems.teachmate.curriculum.application.command.CreateTopicCommand;
import com.ems.teachmate.curriculum.application.command.ReorderTopicsCommand;
import com.ems.teachmate.curriculum.application.command.UpdateTopicCommand;
import com.ems.teachmate.curriculum.application.port.out.CurriculumChangeStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.port.out.TopicStore;
import com.ems.teachmate.curriculum.application.query.TopicView;
import com.ems.teachmate.curriculum.application.service.CurriculumAccess;
import com.ems.teachmate.curriculum.application.service.TopicService;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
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
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class TopicServiceTests {
  private static final Instant NOW = Instant.parse("2026-10-17T07:00:00Z");
  private static final TenantContext TEACHER =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "topic-service-test");

  private final TopicStore topics = mock(TopicStore.class);
  private final CurriculumChangeStore changes = mock(CurriculumChangeStore.class);
  private final SubjectStore subjects = mock(SubjectStore.class);
  private final RbacStore rbac = mock(RbacStore.class);
  private final TopicService service =
      new TopicService(
          topics, changes, new CurriculumAccess(rbac, subjects), Clock.fixed(NOW, ZoneOffset.UTC));

  private final Subject math = subject("Toán");
  private final Topic first = chapter(math, "Chương 1", 0);
  private final Topic second = chapter(math, "Chương 2", 4);

  @BeforeEach
  void allowTeacher() {
    when(rbac.hasEffectivePermission(TEACHER.accountId(), TEACHER.tenantId(), "CONTENT_AUTHOR"))
        .thenReturn(true);
    subjectIs(math);
    when(topics.findById(TEACHER, first.id())).thenReturn(Optional.of(first));
    when(topics.findById(TEACHER, second.id())).thenReturn(Optional.of(second));
    when(topics.findChildren(TEACHER, math.id(), null)).thenReturn(List.of(first, second));
    when(topics.create(eq(TEACHER), any())).thenAnswer(call -> call.getArgument(1));
    when(topics.save(eq(TEACHER), any())).thenAnswer(call -> call.getArgument(1));
    when(topics.saveAll(eq(TEACHER), anyList())).thenAnswer(call -> call.getArgument(1));
  }

  @Test
  void appendsChapterWithoutParentAndLessonUnderChapter() {
    TopicView chapter =
        service.create(new CreateTopicCommand(TEACHER, math.id(), null, "Chương 3"));
    TopicView lesson =
        service.create(new CreateTopicCommand(TEACHER, math.id(), first.id(), "Bài 1"));

    assertThat(chapter.kind()).isEqualTo("CHAPTER");
    assertThat(chapter.sortOrder()).isEqualTo(5);
    assertThat(chapter.createdAt()).isEqualTo(NOW);
    assertThat(lesson.kind()).isEqualTo("LESSON");
    assertThat(lesson.parentId()).isEqualTo(first.id());
    assertThat(lesson.sortOrder()).isZero();
    List<CurriculumChange> history = recorded(2);
    assertThat(history)
        .extracting(CurriculumChange::action)
        .containsOnly(CurriculumChangeAction.CREATED);
    assertThat(history.getFirst().nodeType()).isEqualTo(CurriculumNodeType.CHAPTER);
    assertThat(history.getFirst().nodeId()).isEqualTo(chapter.id());
    assertThat(history.getFirst().parentAfter()).isNull();
    assertThat(history.getLast().nodeType()).isEqualTo(CurriculumNodeType.LESSON);
    assertThat(history.getLast().nodeId()).isEqualTo(lesson.id());
    assertThat(history.getLast().parentAfter()).isEqualTo(first.id());
    assertThat(history.getLast().parentNameAfter()).isEqualTo(first.name());
  }

  @Test
  void rejectsParentFromAnotherSubjectOrMissingParent() {
    Topic physicsChapter = chapter(subject("Vật lí"), "Chương 1", 0);
    when(topics.findById(TEACHER, physicsChapter.id())).thenReturn(Optional.of(physicsChapter));
    UUID unknown = UUID.randomUUID();
    when(topics.findById(TEACHER, unknown)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () ->
                service.create(
                    new CreateTopicCommand(TEACHER, math.id(), physicsChapter.id(), "Bài 1")))
        .isInstanceOfSatisfying(
            InvalidCurriculumDataException.class,
            exception ->
                assertThat(exception.errorCode()).isEqualTo(CurriculumErrorCode.INVALID_PARENT));
    assertThatThrownBy(
            () -> service.create(new CreateTopicCommand(TEACHER, math.id(), unknown, "Bài 1")))
        .isInstanceOf(CurriculumNotFoundException.class);
    verifyNoInteractions(changes);
  }

  @Test
  void renamesAndMovesLessonToTheEndOfAnotherChapter() {
    Topic lesson = Topic.createLesson(first, "Bài 1", 0, TEACHER.accountId(), NOW);
    when(topics.findById(TEACHER, lesson.id())).thenReturn(Optional.of(lesson));
    when(topics.findChildren(TEACHER, math.id(), second.id()))
        .thenReturn(List.of(Topic.createLesson(second, "Bài 5", 2, TEACHER.accountId(), NOW)));

    TopicView moved =
        service.update(new UpdateTopicCommand(TEACHER, lesson.id(), "Bài 1. Mệnh đề", second.id()));

    assertThat(moved.name()).isEqualTo("Bài 1. Mệnh đề");
    assertThat(moved.parentId()).isEqualTo(second.id());
    assertThat(moved.sortOrder()).isEqualTo(3);
    List<CurriculumChange> history = recorded(1);
    assertThat(history)
        .extracting(CurriculumChange::action)
        .containsExactly(CurriculumChangeAction.RENAMED, CurriculumChangeAction.MOVED);
    assertThat(history).extracting(CurriculumChange::nameBefore).containsOnly(lesson.name());
    assertThat(history).extracting(CurriculumChange::nameAfter).containsOnly(moved.name());
    CurriculumChange move = history.getLast();
    assertThat(move.parentBefore()).isEqualTo(first.id());
    assertThat(move.parentAfter()).isEqualTo(second.id());
    assertThat(move.parentNameBefore()).isEqualTo(first.name());
    assertThat(move.parentNameAfter()).isEqualTo(second.name());
    InOrder writes = inOrder(topics, changes);
    writes.verify(topics).save(eq(TEACHER), any());
    writes.verify(changes).append(eq(TEACHER), anyList());
  }

  @ParameterizedTest
  @CsvSource({",false,", "' Bài 1 ',false,", "Bài mới,false,RENAMED", "Bài 1,true,MOVED"})
  void logsOnlyTheFieldsThatActuallyChange(
      String name, boolean move, CurriculumChangeAction action) {
    Topic lesson = Topic.createLesson(first, "Bài 1", 0, TEACHER.accountId(), NOW);
    when(topics.findById(TEACHER, lesson.id())).thenReturn(Optional.of(lesson));
    service.update(
        new UpdateTopicCommand(TEACHER, lesson.id(), name, move ? second.id() : first.id()));
    if (action == null) verifyNoInteractions(changes);
    else assertThat(recorded(1)).extracting(CurriculumChange::action).containsExactly(action);
  }

  @Test
  void reordersOnlyWhenTheRequestListsExactlyTheCurrentSiblings() {
    List<TopicView> reordered =
        service.reorder(
            new ReorderTopicsCommand(TEACHER, math.id(), null, List.of(second.id(), first.id())));

    assertThat(reordered).extracting(TopicView::name).containsExactly("Chương 2", "Chương 1");
    assertThat(reordered).extracting(TopicView::sortOrder).containsExactly(0, 1);
    CurriculumChange change = recorded(1).getFirst();
    assertThat(change.action()).isEqualTo(CurriculumChangeAction.REORDERED);
    assertThat(change.nodeType()).isEqualTo(CurriculumNodeType.SUBJECT);
    assertThat(change.nodeId()).isEqualTo(math.id());
    for (List<UUID> invalid :
        List.of(
            List.of(first.id()),
            List.of(first.id(), first.id()),
            List.of(first.id(), UUID.randomUUID()))) {
      assertThatThrownBy(
              () -> service.reorder(new ReorderTopicsCommand(TEACHER, math.id(), null, invalid)))
          .isInstanceOfSatisfying(
              InvalidCurriculumDataException.class,
              exception -> {
                assertThat(exception.errorCode()).isEqualTo(CurriculumErrorCode.ORDER_INVALID);
                assertThat(exception.field()).isEqualTo("/topicIds");
              });
    }
    recorded(1);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void logsLessonReorderOnItsChapterOnlyWhenTheOrderChanges(boolean reverse) {
    Topic one = Topic.createLesson(first, "Bài 1", 2, TEACHER.accountId(), NOW);
    Topic two = Topic.createLesson(first, "Bài 2", 7, TEACHER.accountId(), NOW);
    when(topics.findChildren(TEACHER, math.id(), first.id())).thenReturn(List.of(one, two));
    service.reorder(
        new ReorderTopicsCommand(
            TEACHER,
            math.id(),
            first.id(),
            reverse ? List.of(two.id(), one.id()) : List.of(one.id(), two.id())));
    if (!reverse) verifyNoInteractions(changes);
    else {
      CurriculumChange change = recorded(1).getFirst();
      assertThat(change.action()).isEqualTo(CurriculumChangeAction.REORDERED);
      assertThat(change.nodeType()).isEqualTo(CurriculumNodeType.CHAPTER);
      assertThat(change.nodeId()).isEqualTo(first.id());
    }
  }

  @Test
  void rejectsReorderUnderALessonOrAnotherSubjectsChapterEvenWhenTheListIsEmpty() {
    Topic lesson = Topic.createLesson(first, "Bài 1", 0, TEACHER.accountId(), NOW);
    Topic physicsChapter = chapter(subject("Vật lí"), "Chương 1", 0);
    when(topics.findById(TEACHER, lesson.id())).thenReturn(Optional.of(lesson));
    when(topics.findById(TEACHER, physicsChapter.id())).thenReturn(Optional.of(physicsChapter));

    for (ReorderTopicsCommand command :
        List.of(
            new ReorderTopicsCommand(TEACHER, math.id(), lesson.id(), List.of()),
            new ReorderTopicsCommand(TEACHER, math.id(), lesson.id(), List.of(UUID.randomUUID())),
            new ReorderTopicsCommand(TEACHER, math.id(), physicsChapter.id(), List.of()))) {
      assertThatThrownBy(() -> service.reorder(command))
          .isInstanceOfSatisfying(
              InvalidCurriculumDataException.class,
              exception -> {
                assertThat(exception.errorCode()).isEqualTo(CurriculumErrorCode.INVALID_PARENT);
                assertThat(exception.field()).isEqualTo("/parentId");
              });
    }

    verify(topics, never()).findChildren(any(), any(), any());
    verify(topics, never()).saveAll(any(), anyList());
    verifyNoInteractions(changes);
  }

  @Test
  void rejectsReorderUnderAMissingParentEvenWhenTheListIsEmpty() {
    UUID unknown = UUID.randomUUID();
    when(topics.findById(TEACHER, unknown)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () -> service.reorder(new ReorderTopicsCommand(TEACHER, math.id(), unknown, List.of())))
        .isInstanceOf(CurriculumNotFoundException.class);

    verify(topics, never()).findChildren(any(), any(), any());
    verify(topics, never()).saveAll(any(), anyList());
    verifyNoInteractions(changes);
  }

  @Test
  void doesNotLogChapterReorderWhenIdsStayInTheSameOrderDespiteSortOrderGaps() {
    service.reorder(
        new ReorderTopicsCommand(TEACHER, math.id(), null, List.of(first.id(), second.id())));
    verifyNoInteractions(changes);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void logsDeletedNodesWithTheirParentLabelAfterSuccessfulDeletion(boolean lesson) {
    Topic node = lesson ? Topic.createLesson(first, "Bài 1", 0, TEACHER.accountId(), NOW) : first;
    when(topics.findById(TEACHER, node.id())).thenReturn(Optional.of(node));
    service.delete(TEACHER, node.id());
    CurriculumChange change = recorded(1).getFirst();
    assertThat(change.action()).isEqualTo(CurriculumChangeAction.DELETED);
    assertThat(change.nodeId()).isEqualTo(node.id());
    assertThat(change.nameBefore()).isEqualTo(node.name());
    assertThat(change.parentBefore()).isEqualTo(lesson ? first.id() : null);
    assertThat(change.parentNameBefore()).isEqualTo(lesson ? first.name() : null);
    InOrder writes = inOrder(topics, changes);
    writes.verify(topics).delete(TEACHER, node);
    writes.verify(changes).append(eq(TEACHER), anyList());
  }

  @Test
  void doesNotLogWhenPersistenceRejectsTheWrite() {
    InvalidCurriculumDataException duplicate =
        new InvalidCurriculumDataException(CurriculumErrorCode.NAME_DUPLICATE, "/name");
    when(topics.create(eq(TEACHER), any())).thenThrow(duplicate);
    when(topics.save(eq(TEACHER), any())).thenThrow(duplicate);
    when(topics.saveAll(eq(TEACHER), anyList())).thenThrow(duplicate);
    doThrow(new CurriculumConflictException(CurriculumErrorCode.HAS_CHILDREN))
        .when(topics)
        .delete(TEACHER, first);
    assertThatThrownBy(
            () -> service.create(new CreateTopicCommand(TEACHER, math.id(), null, "Trùng")))
        .isSameAs(duplicate);
    assertThatThrownBy(
            () -> service.update(new UpdateTopicCommand(TEACHER, first.id(), "Trùng", null)))
        .isSameAs(duplicate);
    assertThatThrownBy(
            () ->
                service.reorder(
                    new ReorderTopicsCommand(
                        TEACHER, math.id(), null, List.of(second.id(), first.id()))))
        .isSameAs(duplicate);
    assertThatThrownBy(() -> service.delete(TEACHER, first.id()))
        .isInstanceOf(CurriculumConflictException.class);
    verifyNoInteractions(changes);
  }

  @Test
  void locksTheSubjectBeforeReadingTheTopic() {
    service.update(new UpdateTopicCommand(TEACHER, first.id(), "Chương mới", null));
    service.delete(TEACHER, first.id());
    InOrder writes = inOrder(subjects, topics);
    for (int call = 0; call < 2; call++) {
      writes.verify(subjects).findForUpdateByTopic(TEACHER, first.id());
      writes.verify(topics).findById(TEACHER, first.id());
    }
  }

  @Test
  void archivedSubjectHierarchyIsReadOnly() {
    subjectIs(math.archive(NOW));

    assertThatThrownBy(
            () -> service.create(new CreateTopicCommand(TEACHER, math.id(), null, "Chương 3")))
        .isInstanceOf(CurriculumConflictException.class);
    assertThatThrownBy(() -> service.delete(TEACHER, first.id()))
        .isInstanceOf(CurriculumConflictException.class);
    verify(topics, never()).create(any(), any());
    verify(topics, never()).delete(any(), any());
    verifyNoInteractions(changes);
  }

  @Test
  void requiresAuthorPermissionAndHidesOtherWorkspaces() {
    TenantContext student = new TenantContext(TEACHER.tenantId(), UUID.randomUUID(), "student");
    UUID foreignTopic = UUID.randomUUID();
    when(topics.findById(TEACHER, foreignTopic)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () -> service.create(new CreateTopicCommand(student, math.id(), null, "Chương 3")))
        .isInstanceOf(CurriculumAccessDeniedException.class);
    assertThatThrownBy(() -> service.delete(student, foreignTopic))
        .isInstanceOf(CurriculumAccessDeniedException.class);
    assertThatThrownBy(() -> service.delete(TEACHER, foreignTopic))
        .isInstanceOf(CurriculumNotFoundException.class);
    verifyNoInteractions(changes);

    service.delete(TEACHER, first.id());
    verify(topics).delete(TEACHER, first);
  }

  private void subjectIs(Subject subject) {
    when(subjects.findForUpdate(TEACHER, math.id())).thenReturn(Optional.of(subject));
    when(subjects.findForUpdateByTopic(eq(TEACHER), any())).thenReturn(Optional.of(subject));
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
            });
    return history;
  }

  private static Subject subject(String name) {
    return Subject.create(TEACHER.tenantId(), name, "Lớp 10", null, TEACHER.accountId(), NOW);
  }

  private static Topic chapter(Subject subject, String name, int sortOrder) {
    return Topic.createChapter(subject, name, sortOrder, TEACHER.accountId(), NOW);
  }
}
