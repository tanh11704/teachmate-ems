package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.port.out.TopicStore;
import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
class TopicPersistenceTests {
  private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MICROS);

  @Autowired SubjectStore subjects;

  @Autowired TopicStore topics;

  @Autowired JdbcTemplate jdbc;

  private TenantContext teacher;
  private Subject math;

  @BeforeEach
  void createSubject() {
    teacher = newTeacherWorkspace();
    math = subject(teacher, "Toán");
  }

  @Test
  void storesChaptersAndLessonsInStableSiblingOrderWithinTheWorkspace() {
    Topic second = topics.create(teacher, chapter(math, "Chương 2", 1));
    Topic first = topics.create(teacher, chapter(math, "Chương 1", 0));
    Topic lesson = topics.create(teacher, Topic.createLesson(first, "Bài 1", 0, author(), NOW));

    assertThat(topics.findChildren(teacher, math.id(), null)).containsExactly(first, second);
    assertThat(topics.findChildren(teacher, math.id(), first.id())).containsExactly(lesson);
    assertThat(topics.findById(teacher, lesson.id())).contains(lesson);

    TenantContext other = newTeacherWorkspace();
    assertThat(topics.findById(other, lesson.id())).isEmpty();
    assertThat(topics.findChildren(other, math.id(), null)).isEmpty();
  }

  @Test
  void rejectsDuplicateSiblingNamesIgnoringCaseButAllowsThemElsewhere() {
    Topic first = topics.create(teacher, chapter(math, "Chương 1", 0));
    Topic second = topics.create(teacher, chapter(math, "Chương 2", 1));
    topics.create(teacher, Topic.createLesson(first, "Bài 1", 0, author(), NOW));

    assertDuplicate(() -> topics.create(teacher, chapter(math, "CHƯƠNG 1", 2)));
    assertDuplicate(
        () -> topics.create(teacher, Topic.createLesson(first, "bài 1", 1, author(), NOW)));
    assertThat(topics.create(teacher, Topic.createLesson(second, "Bài 1", 0, author(), NOW)))
        .isNotNull();
    assertThat(topics.create(teacher, chapter(subject(teacher, "Vật lí"), "Chương 1", 0)))
        .isNotNull();
  }

  @Test
  void savesReorderedAndMovedTopicsTogether() {
    Topic first = topics.create(teacher, chapter(math, "Chương 1", 0));
    Topic second = topics.create(teacher, chapter(math, "Chương 2", 1));
    Topic lesson = topics.create(teacher, Topic.createLesson(first, "Bài 1", 0, author(), NOW));

    topics.saveAll(teacher, List.of(second.withSortOrder(0, NOW), first.withSortOrder(1, NOW)));
    topics.save(teacher, lesson.moveTo(second, 0, NOW));

    assertThat(topics.findChildren(teacher, math.id(), null))
        .extracting(Topic::name)
        .containsExactly("Chương 2", "Chương 1");
    assertThat(topics.findChildren(teacher, math.id(), second.id()))
        .extracting(Topic::id)
        .containsExactly(lesson.id());
  }

  @Test
  void rejectsDeletingTopicsThatStillHaveChildren() {
    Topic chapter = topics.create(teacher, chapter(math, "Chương 1", 0));
    Topic lesson = topics.create(teacher, Topic.createLesson(chapter, "Bài 1", 0, author(), NOW));
    jdbc.update(
        """
        INSERT INTO curriculum.concepts
          (id, workspace_id, subject_id, topic_id, name, sort_order, created_by)
        VALUES (?, ?, ?, ?, 'Mệnh đề', 0, ?)
        """,
        UUID.randomUUID(),
        teacher.tenantId(),
        math.id(),
        lesson.id(),
        teacher.accountId());

    assertHasChildren(() -> topics.delete(teacher, chapter));
    assertHasChildren(() -> topics.delete(teacher, lesson));

    jdbc.update("DELETE FROM curriculum.concepts WHERE topic_id = ?", lesson.id());
    topics.delete(teacher, lesson);
    topics.delete(teacher, chapter);
    assertThat(topics.findChildren(teacher, math.id(), null)).isEmpty();
  }

  private static void assertDuplicate(Runnable action) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            InvalidCurriculumDataException.class,
            exception ->
                assertThat(exception.errorCode()).isEqualTo(CurriculumErrorCode.NAME_DUPLICATE));
  }

  private static void assertHasChildren(Runnable action) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            CurriculumConflictException.class,
            exception ->
                assertThat(exception.errorCode()).isEqualTo(CurriculumErrorCode.HAS_CHILDREN));
  }

  private Topic chapter(Subject subject, String name, int sortOrder) {
    return Topic.createChapter(subject, name, sortOrder, author(), NOW);
  }

  private UUID author() {
    return teacher.accountId();
  }

  private Subject subject(TenantContext tenant, String name) {
    return subjects.create(
        tenant, Subject.create(tenant.tenantId(), name, "Lớp 10", null, tenant.accountId(), NOW));
  }

  private TenantContext newTeacherWorkspace() {
    UUID accountId = UUID.randomUUID();
    UUID workspaceId = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO identity.accounts (id, email, password_hash) VALUES (?, ?, 'test-hash')",
        accountId,
        "curriculum-" + accountId + "@example.test");
    jdbc.update(
        "INSERT INTO organization.workspaces (id, name, type) VALUES (?, 'Không gian cá nhân', 'PERSONAL')",
        workspaceId);
    return new TenantContext(workspaceId, accountId, "curriculum-test");
  }
}
