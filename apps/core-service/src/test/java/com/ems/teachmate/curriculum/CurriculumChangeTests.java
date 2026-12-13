package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import com.ems.teachmate.curriculum.domain.model.CurriculumChangeAction;
import com.ems.teachmate.curriculum.domain.model.CurriculumNodeType;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.Topic;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CurriculumChangeTests {
  private static final UUID WORKSPACE = UUID.randomUUID();
  private static final UUID AUTHOR = UUID.randomUUID();
  private static final UUID ACTOR = UUID.randomUUID();
  private static final Instant NOW = Instant.parse("2026-10-20T07:00:00Z");
  private static final Instant LATER = Instant.parse("2026-10-20T08:00:00Z");
  private final Subject subject = Subject.create(WORKSPACE, " Toán ", "Lớp 10", null, AUTHOR, NOW);
  private final Topic chapter = Topic.createChapter(subject, "Chương 1", 0, AUTHOR, NOW);
  private final Topic lesson = Topic.createLesson(chapter, "Bài 1", 0, AUTHOR, NOW);
  private final Concept concept =
      Concept.create(lesson, " Mệnh đề ", "Nội dung ban đầu", 0, AUTHOR, NOW);

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void recordsPublishedPrerequisiteIdentityAndName(boolean added) {
    UUID prerequisiteId = UUID.randomUUID();
    CurriculumChange change =
        added
            ? CurriculumChange.prerequisiteAdded(concept, prerequisiteId, "Đạo hàm", ACTOR, LATER)
            : CurriculumChange.prerequisiteRemoved(
                concept, prerequisiteId, "Đạo hàm", ACTOR, LATER);
    assertThat(change.nodeId()).isEqualTo(concept.id());
    assertThat(change.relatedNodeId()).isEqualTo(prerequisiteId);
    assertThat(change.relatedName()).isEqualTo("Đạo hàm");
    assertThat(change.action())
        .isEqualTo(
            added
                ? CurriculumChangeAction.PREREQUISITE_ADDED
                : CurriculumChangeAction.PREREQUISITE_REMOVED);
  }

  @Test
  void capturesTheSubjectLabelAndActualActorWithAUniqueChangeId() {
    CurriculumChange created = CurriculumChange.created(subject, ACTOR, LATER);

    assertSubjectChange(created, CurriculumChangeAction.CREATED, null, "Toán");
    assertThat(created.id()).isNotEqualTo(CurriculumChange.created(subject, ACTOR, LATER).id());
    Subject renamed = subject.update("Toán học", "Lớp 10", null, LATER);
    assertThat(renamed.name()).isEqualTo("Toán học");
    assertThat(created.nameAfter()).isEqualTo("Toán");
  }

  @Test
  void recordsSubjectArchivingAndChapterReorderingWithoutParentColumns() {
    assertSubjectChange(
        CurriculumChange.archived(subject.archive(LATER), ACTOR, LATER),
        CurriculumChangeAction.ARCHIVED,
        null,
        "Toán");
    assertSubjectChange(
        CurriculumChange.reordered(subject, ACTOR, LATER),
        CurriculumChangeAction.REORDERED,
        null,
        "Toán");
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void capturesBeforeAndAfterLabelsEvenWhenOnlyOtherSubjectInformationChanges(boolean rename) {
    Subject updated = subject.update(rename ? "Toán học" : "Toán", "Lớp 11", "GDPT 2018", LATER);

    assertSubjectChange(
        CurriculumChange.subjectUpdated(subject, updated, ACTOR, LATER),
        CurriculumChangeAction.SUBJECT_UPDATED,
        "Toán",
        updated.name());
  }

  @Test
  void distinguishesChaptersFromLessons() {
    assertThat(CurriculumNodeType.of(chapter)).isEqualTo(CurriculumNodeType.CHAPTER);
    assertThat(CurriculumNodeType.of(lesson)).isEqualTo(CurriculumNodeType.LESSON);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void capturesCreatedChapterOrLessonAndItsParentLabel(boolean isLesson) {
    Topic topic = isLesson ? lesson : chapter;
    Topic parent = isLesson ? chapter : null;
    CurriculumChange change = CurriculumChange.created(topic, parent, ACTOR, LATER);

    assertTopicChange(change, topic, CurriculumChangeAction.CREATED);
    assertThat(change.nameBefore()).isNull();
    assertThat(change.nameAfter()).isEqualTo(topic.name());
    assertThat(change.parentBefore()).isNull();
    assertThat(change.parentNameBefore()).isNull();
    assertThat(change.parentAfter()).isEqualTo(isLesson ? chapter.id() : null);
    assertThat(change.parentNameAfter()).isEqualTo(isLesson ? chapter.name() : null);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void capturesRenamedChapterOrLessonWithoutImplyingAParentChange(boolean isLesson) {
    Topic before = isLesson ? lesson : chapter;
    Topic after = before.rename(" Tên mới ", LATER);
    CurriculumChange change = CurriculumChange.renamed(before, after, ACTOR, LATER);

    assertTopicChange(change, after, CurriculumChangeAction.RENAMED);
    assertThat(change.nameBefore()).isEqualTo(before.name());
    assertThat(change.nameAfter()).isEqualTo("Tên mới");
    assertNoParentChange(change);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void capturesMovedLessonWithBothChapterLabelsAndAnySimultaneousRename(boolean rename) {
    Topic otherChapter = Topic.createChapter(subject, "Chương 2", 1, AUTHOR, NOW);
    Topic after =
        (rename ? lesson.rename("Bài đổi tên", LATER) : lesson).moveTo(otherChapter, 0, LATER);
    CurriculumChange change =
        CurriculumChange.moved(lesson, after, chapter, otherChapter, ACTOR, LATER);

    assertTopicChange(change, after, CurriculumChangeAction.MOVED);
    assertThat(change.nameBefore()).isEqualTo("Bài 1");
    assertThat(change.nameAfter()).isEqualTo(rename ? "Bài đổi tên" : "Bài 1");
    assertThat(change.parentBefore()).isEqualTo(chapter.id());
    assertThat(change.parentAfter()).isEqualTo(otherChapter.id());
    assertThat(change.parentNameBefore()).isEqualTo("Chương 1");
    assertThat(change.parentNameAfter()).isEqualTo("Chương 2");
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void recordsReorderingAtTheContainerRatherThanItsChildren(boolean isLesson) {
    Topic parent = isLesson ? lesson : chapter;
    CurriculumChange change = CurriculumChange.reordered(parent, ACTOR, LATER);

    assertTopicChange(change, parent, CurriculumChangeAction.REORDERED);
    assertThat(change.nameBefore()).isNull();
    assertThat(change.nameAfter()).isEqualTo(parent.name());
    assertNoParentChange(change);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void capturesDeletedChapterOrLessonWithOnlyItsPreviousParent(boolean isLesson) {
    Topic topic = isLesson ? lesson : chapter;
    Topic parent = isLesson ? chapter : null;
    CurriculumChange change = CurriculumChange.deleted(topic, parent, ACTOR, LATER);

    assertTopicChange(change, topic, CurriculumChangeAction.DELETED);
    assertThat(change.nameBefore()).isEqualTo(topic.name());
    assertThat(change.nameAfter()).isNull();
    assertThat(change.parentBefore()).isEqualTo(isLesson ? chapter.id() : null);
    assertThat(change.parentNameBefore()).isEqualTo(isLesson ? chapter.name() : null);
    assertThat(change.parentAfter()).isNull();
    assertThat(change.parentNameAfter()).isNull();
  }

  @Test
  void capturesCreatedConceptWithItsLessonAndASeparateChangeIdentity() {
    CurriculumChange change = CurriculumChange.created(concept, lesson, ACTOR, LATER);

    assertConceptChange(change, concept, CurriculumChangeAction.CREATED);
    assertThat(change.id())
        .isNotEqualTo(CurriculumChange.created(concept, lesson, ACTOR, LATER).id());
    assertThat(change.nameBefore()).isNull();
    assertThat(change.nameAfter()).isEqualTo("Mệnh đề");
    assertThat(change.parentBefore()).isNull();
    assertThat(change.parentNameBefore()).isNull();
    assertThat(change.parentAfter()).isEqualTo(lesson.id());
    assertThat(change.parentNameAfter()).isEqualTo("Bài 1");
  }

  @Test
  void capturesRenamedConceptWithoutRecordingUnrelatedParentColumns() {
    Concept after = concept.update(" Mệnh đề phủ định ", concept.description(), LATER);
    CurriculumChange change = CurriculumChange.renamed(concept, after, ACTOR, LATER);

    assertConceptChange(change, after, CurriculumChangeAction.RENAMED);
    assertThat(change.nameBefore()).isEqualTo("Mệnh đề");
    assertThat(change.nameAfter()).isEqualTo("Mệnh đề phủ định");
    assertNoParentChange(change);
  }

  @ParameterizedTest
  @ValueSource(strings = {"Mô tả mới", ""})
  void recordsDescriptionEditingAndClearingUsingOnlyTheConceptLabel(String description) {
    Concept after = concept.update(concept.name(), description, LATER);
    CurriculumChange change = CurriculumChange.descriptionChanged(after, ACTOR, LATER);

    assertConceptChange(change, after, CurriculumChangeAction.DESCRIPTION_CHANGED);
    assertThat(change.nameBefore()).isNull();
    assertThat(change.nameAfter()).isEqualTo("Mệnh đề");
    assertNoParentChange(change);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void capturesConceptMovementWithBothLessonLabelsAndAnySimultaneousRename(boolean rename) {
    Topic newLesson = Topic.createLesson(chapter, "Bài 2", 1, AUTHOR, NOW);
    Concept after =
        (rename ? concept.update("Tên mới", concept.description(), LATER) : concept)
            .moveTo(newLesson, 0, LATER);
    CurriculumChange change =
        CurriculumChange.moved(concept, after, lesson, newLesson, ACTOR, LATER);

    assertConceptChange(change, after, CurriculumChangeAction.MOVED);
    assertThat(change.nameBefore()).isEqualTo("Mệnh đề");
    assertThat(change.nameAfter()).isEqualTo(rename ? "Tên mới" : "Mệnh đề");
    assertThat(change.parentBefore()).isEqualTo(lesson.id());
    assertThat(change.parentAfter()).isEqualTo(newLesson.id());
    assertThat(change.parentNameBefore()).isEqualTo("Bài 1");
    assertThat(change.parentNameAfter()).isEqualTo("Bài 2");
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void recordsConceptArchivingOrRestoringWithoutImplyingARenameOrMove(boolean restore) {
    Concept archived = concept.archive(LATER);
    Concept current = restore ? archived.restore(LATER) : archived;
    CurriculumChange change =
        restore
            ? CurriculumChange.restored(current, ACTOR, LATER)
            : CurriculumChange.archived(current, ACTOR, LATER);

    assertConceptChange(
        change,
        current,
        restore ? CurriculumChangeAction.RESTORED : CurriculumChangeAction.ARCHIVED);
    assertThat(change.nameBefore()).isNull();
    assertThat(change.nameAfter()).isEqualTo("Mệnh đề");
    assertNoParentChange(change);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void capturesDeletingAnActiveOrArchivedConceptAndItsPreviousLesson(boolean archived) {
    Concept deleted = archived ? concept.archive(LATER) : concept;
    CurriculumChange change = CurriculumChange.deleted(deleted, lesson, ACTOR, LATER);

    assertConceptChange(change, deleted, CurriculumChangeAction.DELETED);
    assertThat(change.nameBefore()).isEqualTo("Mệnh đề");
    assertThat(change.nameAfter()).isNull();
    assertThat(change.parentBefore()).isEqualTo(lesson.id());
    assertThat(change.parentNameBefore()).isEqualTo("Bài 1");
    assertThat(change.parentAfter()).isNull();
    assertThat(change.parentNameAfter()).isNull();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "id",
        "workspaceId",
        "subjectId",
        "nodeType",
        "nodeId",
        "action",
        "actorId",
        "occurredAt"
      })
  void rejectsMissingChangeIdentityAndAuditMetadata(String field) {
    CurriculumChange valid = CurriculumChange.created(subject, ACTOR, LATER);

    assertThatNullPointerException()
        .isThrownBy(
            () ->
                new CurriculumChange(
                    field.equals("id") ? null : valid.id(),
                    field.equals("workspaceId") ? null : valid.workspaceId(),
                    field.equals("subjectId") ? null : valid.subjectId(),
                    field.equals("nodeType") ? null : valid.nodeType(),
                    field.equals("nodeId") ? null : valid.nodeId(),
                    field.equals("action") ? null : valid.action(),
                    valid.nameBefore(),
                    valid.nameAfter(),
                    valid.parentBefore(),
                    valid.parentAfter(),
                    valid.parentNameBefore(),
                    valid.parentNameAfter(),
                    null,
                    null,
                    field.equals("actorId") ? null : valid.actorId(),
                    field.equals("occurredAt") ? null : valid.occurredAt()))
        .withMessage(field);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void capturesPrerequisiteIdentityAndNameOnTheDependent(boolean added) {
    Concept prerequisite = Concept.create(lesson, "Phân số", null, 1, AUTHOR, NOW);
    CurriculumChange change =
        added
            ? CurriculumChange.prerequisiteAdded(concept, prerequisite, ACTOR, LATER)
            : CurriculumChange.prerequisiteRemoved(concept, prerequisite, ACTOR, LATER);
    assertConceptChange(
        change,
        concept,
        added
            ? CurriculumChangeAction.PREREQUISITE_ADDED
            : CurriculumChangeAction.PREREQUISITE_REMOVED);
    assertThat(change.relatedNodeId()).isEqualTo(prerequisite.id());
    assertThat(change.relatedName()).isEqualTo("Phân số");
    assertNoParentChange(change);
    assertThat(CurriculumChange.created(concept, lesson, ACTOR, LATER).relatedNodeId()).isNull();
  }

  private void assertSubjectChange(
      CurriculumChange change, CurriculumChangeAction action, String nameBefore, String nameAfter) {
    assertThat(change.id()).isNotNull();
    assertThat(change.workspaceId()).isEqualTo(WORKSPACE);
    assertThat(change.subjectId()).isEqualTo(subject.id());
    assertThat(change.nodeType()).isEqualTo(CurriculumNodeType.SUBJECT);
    assertThat(change.nodeId()).isEqualTo(subject.id());
    assertThat(change.action()).isEqualTo(action);
    assertThat(change.nameBefore()).isEqualTo(nameBefore);
    assertThat(change.nameAfter()).isEqualTo(nameAfter);
    assertThat(change.actorId()).isEqualTo(ACTOR);
    assertThat(change.occurredAt()).isEqualTo(LATER);
    assertNoParentChange(change);
  }

  private static void assertTopicChange(
      CurriculumChange change, Topic topic, CurriculumChangeAction action) {
    assertThat(change.id()).isNotNull();
    assertThat(change.workspaceId()).isEqualTo(topic.workspaceId());
    assertThat(change.subjectId()).isEqualTo(topic.subjectId());
    assertThat(change.nodeType())
        .isEqualTo(topic.isLesson() ? CurriculumNodeType.LESSON : CurriculumNodeType.CHAPTER);
    assertThat(change.nodeId()).isEqualTo(topic.id());
    assertThat(change.action()).isEqualTo(action);
    assertThat(change.actorId()).isEqualTo(ACTOR);
    assertThat(change.occurredAt()).isEqualTo(LATER);
  }

  private static void assertConceptChange(
      CurriculumChange change, Concept concept, CurriculumChangeAction action) {
    assertThat(change.id()).isNotNull().isNotEqualTo(concept.id());
    assertThat(change.workspaceId()).isEqualTo(concept.workspaceId());
    assertThat(change.subjectId()).isEqualTo(concept.subjectId());
    assertThat(change.nodeType()).isEqualTo(CurriculumNodeType.CONCEPT);
    assertThat(change.nodeId()).isEqualTo(concept.id());
    assertThat(change.action()).isEqualTo(action);
    assertThat(change.actorId()).isEqualTo(ACTOR);
    assertThat(change.occurredAt()).isEqualTo(LATER);
  }

  private static void assertNoParentChange(CurriculumChange change) {
    assertThat(change)
        .extracting(
            CurriculumChange::parentBefore,
            CurriculumChange::parentAfter,
            CurriculumChange::parentNameBefore,
            CurriculumChange::parentNameAfter)
        .containsOnlyNulls();
  }
}
