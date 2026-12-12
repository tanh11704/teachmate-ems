package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.ConceptPrerequisite;
import com.ems.teachmate.curriculum.domain.model.ConceptStatus;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.SubjectStatus;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.curriculum.domain.model.TopicKind;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CurriculumModelTests {
  private static final UUID WORKSPACE = UUID.randomUUID();
  private static final UUID TEACHER = UUID.randomUUID();
  private static final Instant NOW = Instant.parse("2026-10-17T07:00:00Z");
  private static final Instant LATER = Instant.parse("2026-10-17T08:00:00Z");

  private final Subject subject =
      Subject.create(WORKSPACE, "  Toán  ", " Lớp 10 ", "  ", TEACHER, NOW);
  private final Topic chapter = Topic.createChapter(subject, "Chương 1. Mệnh đề", 0, TEACHER, NOW);
  private final Topic lesson = Topic.createLesson(chapter, "Bài 1. Mệnh đề", 0, TEACHER, NOW);

  @Test
  void restoresArchivedSubjectPreservingIdentityAndRejectsActiveSubject() {
    Subject restored = subject.archive(NOW).restore(LATER);
    assertThat(restored)
        .isEqualTo(
            new Subject(
                subject.id(),
                WORKSPACE,
                subject.name(),
                subject.gradeLevel(),
                subject.framework(),
                SubjectStatus.ACTIVE,
                TEACHER,
                NOW,
                LATER));
    restored.requireActive();
    assertThatThrownBy(() -> restored.restore(LATER))
        .isInstanceOfSatisfying(
            CurriculumConflictException.class,
            exception ->
                assertThat(exception.errorCode()).isEqualTo(CurriculumErrorCode.SUBJECT_ACTIVE));
  }

  @Test
  void prerequisiteCannotReferToItself() {
    UUID conceptId = UUID.randomUUID();
    assertInvalid(
        () ->
            new ConceptPrerequisite(
                WORKSPACE, subject.id(), subject.id(), conceptId, conceptId, TEACHER, NOW),
        CurriculumErrorCode.PREREQUISITE_SELF,
        "/prerequisiteId");
  }

  @Test
  void createsActiveSubjectWithNormalizedText() {
    assertThat(subject.name()).isEqualTo("Toán");
    assertThat(subject.gradeLevel()).isEqualTo("Lớp 10");
    assertThat(subject.framework()).isNull();
    assertThat(subject.status()).isEqualTo(SubjectStatus.ACTIVE);
    assertThat(subject.createdAt()).isEqualTo(NOW);
  }

  @Test
  void rejectsInvalidSubjectText() {
    assertInvalid(
        () -> Subject.create(WORKSPACE, " ", "Lớp 10", null, TEACHER, NOW),
        CurriculumErrorCode.NAME_INVALID,
        "/name");
    assertInvalid(
        () -> Subject.create(WORKSPACE, "x".repeat(161), "Lớp 10", null, TEACHER, NOW),
        CurriculumErrorCode.NAME_INVALID,
        "/name");
    assertInvalid(
        () -> Subject.create(WORKSPACE, "Toán", null, null, TEACHER, NOW),
        CurriculumErrorCode.GRADE_LEVEL_INVALID,
        "/gradeLevel");
    assertInvalid(
        () -> Subject.create(WORKSPACE, "Toán", "Lớp 10", "x".repeat(121), TEACHER, NOW),
        CurriculumErrorCode.FRAMEWORK_INVALID,
        "/framework");
  }

  @Test
  void archivedSubjectIsReadOnlyAndArchiveIsIdempotent() {
    Subject archived = subject.archive(LATER);

    assertThat(archived.status()).isEqualTo(SubjectStatus.ARCHIVED);
    assertThat(archived.updatedAt()).isEqualTo(LATER);
    assertThat(archived.archive(NOW)).isSameAs(archived);
    assertThatThrownBy(() -> archived.update("Toán", "Lớp 11", null, LATER))
        .isInstanceOfSatisfying(
            CurriculumConflictException.class,
            exception ->
                assertThat(exception.errorCode()).isEqualTo(CurriculumErrorCode.SUBJECT_ARCHIVED));
    assertThatThrownBy(archived::requireActive).isInstanceOf(CurriculumConflictException.class);
  }

  @Test
  void buildsTheFourLevelHierarchyWithinOneSubject() {
    Concept concept = Concept.create(lesson, " Mệnh đề phủ định ", " ", 0, TEACHER, NOW);

    assertThat(chapter.kind()).isEqualTo(TopicKind.CHAPTER);
    assertThat(chapter.parentId()).isNull();
    assertThat(lesson.parentId()).isEqualTo(chapter.id());
    assertThat(lesson.subjectId()).isEqualTo(subject.id());
    assertThat(concept.topicId()).isEqualTo(lesson.id());
    assertThat(concept.subjectId()).isEqualTo(subject.id());
    assertThat(concept.workspaceId()).isEqualTo(WORKSPACE);
    assertThat(concept.name()).isEqualTo("Mệnh đề phủ định");
    assertThat(concept.description()).isNull();
    assertThat(concept.status()).isEqualTo(ConceptStatus.ACTIVE);
  }

  @Test
  void archivesAndRestoresConceptWithoutChangingItsIdentity() {
    Concept concept = Concept.create(lesson, "Mệnh đề", "Khái niệm", 2, TEACHER, NOW);
    Concept archived = concept.archive(LATER);

    assertThat(archived.status()).isEqualTo(ConceptStatus.ARCHIVED);
    assertThat(archived.updatedAt()).isEqualTo(LATER);
    assertThat(archived.archive(NOW)).isSameAs(archived);
    assertThat(concept.restore(LATER)).isSameAs(concept);
    Concept restored = archived.restore(LATER);
    assertThat(restored).isEqualTo(concept.update(concept.name(), concept.description(), LATER));
    assertThat(restored.restore(NOW)).isSameAs(restored);
  }

  @Test
  void archivedConceptRejectsEditingAndMovingButCanStillBeReordered() {
    Concept archived = Concept.create(lesson, "Mệnh đề", null, 0, TEACHER, NOW).archive(LATER);
    Topic otherLesson = Topic.createLesson(chapter, "Bài 2", 1, TEACHER, NOW);

    for (Runnable action :
        new Runnable[] {
          archived::requireActive,
          () -> archived.update("Tập hợp", "Mô tả mới", LATER),
          () -> archived.moveTo(otherLesson, 1, LATER)
        }) {
      assertThatThrownBy(action::run)
          .isInstanceOfSatisfying(
              CurriculumConflictException.class,
              exception -> {
                assertThat(exception.errorCode()).isEqualTo(CurriculumErrorCode.CONCEPT_ARCHIVED);
                assertThat(exception.getMessage())
                    .isEqualTo(CurriculumErrorCode.CONCEPT_ARCHIVED.message());
              });
    }
    Concept reordered = archived.withSortOrder(3, LATER);
    assertThat(reordered.sortOrder()).isEqualTo(3);
    assertThat(reordered.status()).isEqualTo(ConceptStatus.ARCHIVED);
    assertThat(reordered.id()).isEqualTo(archived.id());
  }

  @Test
  void rejectsLevelsOutOfOrderSoTheTreeCannotContainCycles() {
    assertInvalid(
        () -> Topic.createLesson(lesson, "Bài con", 0, TEACHER, NOW),
        CurriculumErrorCode.INVALID_PARENT,
        "/parentId");
    assertInvalid(
        () -> Concept.create(chapter, "Concept", null, 0, TEACHER, NOW),
        CurriculumErrorCode.INVALID_PARENT,
        "/topicId");
    assertInvalid(
        () -> chapter.moveTo(chapter, 0, LATER), CurriculumErrorCode.INVALID_PARENT, "/parentId");
    assertInvalid(
        () ->
            new Topic(
                UUID.randomUUID(),
                WORKSPACE,
                subject.id(),
                chapter.id(),
                TopicKind.CHAPTER,
                "Chương có cha",
                0,
                TEACHER,
                NOW,
                NOW),
        CurriculumErrorCode.INVALID_PARENT,
        "/parentId");
  }

  @Test
  void movesOnlyWithinTheSameSubject() {
    Topic secondChapter = Topic.createChapter(subject, "Chương 2", 1, TEACHER, NOW);
    Topic otherSubjectChapter =
        Topic.createChapter(
            Subject.create(WORKSPACE, "Vật lí", "Lớp 10", null, TEACHER, NOW),
            "Chương 1",
            0,
            TEACHER,
            NOW);
    Topic otherSubjectLesson = Topic.createLesson(otherSubjectChapter, "Bài 1", 0, TEACHER, NOW);
    Concept concept = Concept.create(lesson, "Mệnh đề kéo theo", null, 0, TEACHER, NOW);

    Topic moved = lesson.moveTo(secondChapter, 3, LATER);
    assertThat(moved.parentId()).isEqualTo(secondChapter.id());
    assertThat(moved.sortOrder()).isEqualTo(3);
    assertThat(moved.updatedAt()).isEqualTo(LATER);
    Topic secondLesson = Topic.createLesson(secondChapter, "Bài 2", 0, TEACHER, NOW);
    assertThat(concept.moveTo(secondLesson, 2, LATER).topicId()).isEqualTo(secondLesson.id());

    assertInvalid(
        () -> lesson.moveTo(otherSubjectChapter, 0, LATER),
        CurriculumErrorCode.INVALID_PARENT,
        "/parentId");
    assertInvalid(
        () -> concept.moveTo(otherSubjectLesson, 0, LATER),
        CurriculumErrorCode.INVALID_PARENT,
        "/topicId");
  }

  @Test
  void validatesTextAndOrderOnEveryChange() {
    Concept concept = Concept.create(lesson, "Mệnh đề", null, 0, TEACHER, NOW);

    assertThat(lesson.rename(" Bài 1. Mệnh đề toán học ", LATER).name())
        .isEqualTo("Bài 1. Mệnh đề toán học");
    assertThat(concept.withSortOrder(4, LATER).sortOrder()).isEqualTo(4);
    assertInvalid(() -> lesson.rename("", LATER), CurriculumErrorCode.NAME_INVALID, "/name");
    assertInvalid(
        () -> concept.update("Mệnh đề", "x".repeat(1001), LATER),
        CurriculumErrorCode.DESCRIPTION_INVALID,
        "/description");
    assertInvalid(
        () -> chapter.withSortOrder(-1, LATER),
        CurriculumErrorCode.SORT_ORDER_INVALID,
        "/sortOrder");
  }

  private static void assertInvalid(Runnable action, CurriculumErrorCode code, String field) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            InvalidCurriculumDataException.class,
            exception -> {
              assertThat(exception.errorCode()).isEqualTo(code);
              assertThat(exception.field()).isEqualTo(field);
              assertThat(exception.getMessage()).isEqualTo(code.message());
            });
  }
}
