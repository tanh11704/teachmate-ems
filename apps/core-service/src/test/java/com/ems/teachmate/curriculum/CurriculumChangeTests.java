package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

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
    Topic chapter = Topic.createChapter(subject, "Chương 1", 0, AUTHOR, NOW);
    Topic lesson = Topic.createLesson(chapter, "Bài 1", 0, AUTHOR, NOW);

    assertThat(CurriculumNodeType.of(chapter)).isEqualTo(CurriculumNodeType.CHAPTER);
    assertThat(CurriculumNodeType.of(lesson)).isEqualTo(CurriculumNodeType.LESSON);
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
                    field.equals("actorId") ? null : valid.actorId(),
                    field.equals("occurredAt") ? null : valid.occurredAt()))
        .withMessage(field);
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
    assertThat(change)
        .extracting(
            CurriculumChange::parentBefore,
            CurriculumChange::parentAfter,
            CurriculumChange::parentNameBefore,
            CurriculumChange::parentNameAfter)
        .containsOnlyNulls();
  }
}
