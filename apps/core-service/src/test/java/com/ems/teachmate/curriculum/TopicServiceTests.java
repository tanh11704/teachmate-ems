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

import com.ems.teachmate.curriculum.application.command.CreateTopicCommand;
import com.ems.teachmate.curriculum.application.command.ReorderTopicsCommand;
import com.ems.teachmate.curriculum.application.command.UpdateTopicCommand;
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

class TopicServiceTests {
  private static final Instant NOW = Instant.parse("2026-10-17T07:00:00Z");
  private static final TenantContext TEACHER =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "topic-service-test");

  private final TopicStore topics = mock(TopicStore.class);
  private final SubjectStore subjects = mock(SubjectStore.class);
  private final RbacStore rbac = mock(RbacStore.class);
  private final TopicService service =
      new TopicService(
          topics, new CurriculumAccess(rbac, subjects), Clock.fixed(NOW, ZoneOffset.UTC));

  private final Subject math = subject("Toán");
  private final Topic first = chapter(math, "Chương 1", 0);
  private final Topic second = chapter(math, "Chương 2", 4);

  @BeforeEach
  void allowTeacher() {
    when(rbac.hasEffectivePermission(TEACHER.accountId(), TEACHER.tenantId(), "CONTENT_AUTHOR"))
        .thenReturn(true);
    when(subjects.findById(TEACHER, math.id())).thenReturn(Optional.of(math));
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
  }

  @Test
  void reordersOnlyWhenTheRequestListsExactlyTheCurrentSiblings() {
    List<TopicView> reordered =
        service.reorder(
            new ReorderTopicsCommand(TEACHER, math.id(), null, List.of(second.id(), first.id())));

    assertThat(reordered).extracting(TopicView::name).containsExactly("Chương 2", "Chương 1");
    assertThat(reordered).extracting(TopicView::sortOrder).containsExactly(0, 1);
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
  }

  @Test
  void archivedSubjectHierarchyIsReadOnly() {
    Subject archived = math.archive(NOW);
    when(subjects.findById(TEACHER, math.id())).thenReturn(Optional.of(archived));

    assertThatThrownBy(
            () -> service.create(new CreateTopicCommand(TEACHER, math.id(), null, "Chương 3")))
        .isInstanceOf(CurriculumConflictException.class);
    assertThatThrownBy(() -> service.delete(TEACHER, first.id()))
        .isInstanceOf(CurriculumConflictException.class);
    verify(topics, never()).create(any(), any());
    verify(topics, never()).delete(any(), any());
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

    service.delete(TEACHER, first.id());
    verify(topics).delete(TEACHER, first);
  }

  private static Subject subject(String name) {
    return Subject.create(TEACHER.tenantId(), name, "Lớp 10", null, TEACHER.accountId(), NOW);
  }

  private static Topic chapter(Subject subject, String name, int sortOrder) {
    return Topic.createChapter(subject, name, sortOrder, TEACHER.accountId(), NOW);
  }
}
