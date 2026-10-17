package com.ems.teachmate.curriculum.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.curriculum.domain.exception.CurriculumVersionConflictException;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class CurriculumTests {
  private final UUID subjectId = UUID.randomUUID();
  private final UUID curriculumId = UUID.randomUUID();
  private final UUID chapterId = UUID.randomUUID();
  private final UUID lessonId = UUID.randomUUID();

  @Test
  void modelsSubjectAndGradeWithChapterLessonHierarchy() {
    Subject subject = new Subject(subjectId, " math ", " Toa\u0301n ");
    Curriculum curriculum = platform(curriculumId, items(curriculumId));
    assertThat(subject.code()).isEqualTo("math");
    assertThat(subject.name()).isEqualTo("Toán");
    assertThat(curriculum.subjectId()).isEqualTo(subject.id());
    assertThat(curriculum.gradeLevel()).isEqualTo("12");
    assertThat(curriculum.version()).isEqualTo("2026.1");
    assertThat(curriculum.items().get(1).parentId()).isEqualTo(chapterId);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "\t"})
  void rejectsMissingText(String blank) {
    invalid(() -> new Subject(subjectId, blank, "Toán"));
    invalid(() -> new Subject(subjectId, "math", blank));
    invalid(
        () ->
            new CurriculumItem(
                chapterId,
                curriculumId,
                null,
                CurriculumItemType.CHAPTER,
                blank,
                "Hàm số",
                1,
                null));
    invalid(
        () ->
            new CurriculumItem(
                chapterId,
                curriculumId,
                null,
                CurriculumItemType.CHAPTER,
                "functions",
                blank,
                1,
                null));
    for (String field : List.of("code", "name", "grade", "version", "author", "source")) {
      invalid(
          () ->
              new Curriculum(
                  curriculumId,
                  subjectId,
                  field.equals("code") ? blank : "math-12",
                  field.equals("name") ? blank : "Toán 12",
                  field.equals("grade") ? blank : "12",
                  field.equals("version") ? blank : "2026.1",
                  CurriculumOwnership.PLATFORM,
                  null,
                  null,
                  null,
                  field.equals("author") ? blank : "Test author",
                  field.equals("source") ? blank : "Test source",
                  items(curriculumId)));
    }
  }

  @Test
  void rejectsMissingIdsAndInvalidItemFields() {
    invalid(() -> new Subject(null, "math", "Toán"));
    invalid(() -> platform(null, items(curriculumId)));
    invalid(
        () ->
            new Curriculum(
                curriculumId,
                null,
                "math-12",
                "Toán",
                "12",
                "v1",
                CurriculumOwnership.PLATFORM,
                null,
                null,
                null,
                "a",
                "s",
                items(curriculumId)));
    invalid(
        () ->
            new CurriculumItem(
                null, curriculumId, null, CurriculumItemType.CHAPTER, "c", "C", 1, null));
    invalid(
        () ->
            new CurriculumItem(
                chapterId, null, null, CurriculumItemType.CHAPTER, "c", "C", 1, null));
    invalid(() -> item(chapterId, null, null, 1));
    invalid(() -> item(chapterId, null, CurriculumItemType.CHAPTER, 0));
    invalid(() -> item(chapterId, null, CurriculumItemType.CHAPTER, -1));
  }

  @Test
  void rejectsMissingOrInconsistentOwnershipAndSelfSource() {
    UUID workspace = UUID.randomUUID();
    UUID teacher = UUID.randomUUID();
    invalid(() -> owned(null, null, null, null));
    invalid(() -> owned(CurriculumOwnership.PLATFORM, workspace, null, null));
    invalid(() -> owned(CurriculumOwnership.PLATFORM, null, teacher, null));
    invalid(() -> owned(CurriculumOwnership.TEACHER, null, teacher, null));
    invalid(() -> owned(CurriculumOwnership.TEACHER, workspace, null, null));
    invalid(() -> owned(CurriculumOwnership.TEACHER, workspace, teacher, curriculumId));
    Curriculum custom = owned(CurriculumOwnership.TEACHER, workspace, teacher, UUID.randomUUID());
    assertThat(custom.workspaceId()).isEqualTo(workspace);
    assertThat(custom.ownerAccountId()).isEqualTo(teacher);
    assertThat(custom.sourceCurriculumId()).isNotEqualTo(curriculumId);
  }

  @Test
  void rejectsEmptyNullDuplicateAndCrossCurriculumItems() {
    invalid(() -> platform(curriculumId, null));
    invalid(() -> platform(curriculumId, List.of()));
    invalid(() -> platform(curriculumId, Arrays.asList(items(curriculumId).get(0), null)));
    invalid(() -> platform(curriculumId, items(UUID.randomUUID())));
    CurriculumItem chapter = items(curriculumId).get(0);
    invalid(() -> platform(curriculumId, List.of(chapter, chapter)));
    invalid(
        () ->
            platform(
                curriculumId,
                List.of(
                    chapter,
                    new CurriculumItem(
                        UUID.randomUUID(),
                        curriculumId,
                        null,
                        CurriculumItemType.CHAPTER,
                        " functions ",
                        "Other",
                        2,
                        null))));
    invalid(
        () ->
            platform(
                curriculumId,
                List.of(
                    chapter,
                    new CurriculumItem(
                        chapterId,
                        curriculumId,
                        null,
                        CurriculumItemType.CHAPTER,
                        "other",
                        "Other",
                        2,
                        null))));
  }

  @Test
  void rejectsInvalidParentsAndCycles() {
    invalid(() -> item(chapterId, lessonId, CurriculumItemType.CHAPTER, 1));
    invalid(() -> item(lessonId, null, CurriculumItemType.LESSON, 1));
    invalid(() -> item(lessonId, lessonId, CurriculumItemType.LESSON, 1));
    invalid(
        () ->
            platform(
                curriculumId, List.of(item(lessonId, chapterId, CurriculumItemType.LESSON, 1))));
    invalid(
        () ->
            platform(
                curriculumId,
                List.of(
                    item(chapterId, lessonId, CurriculumItemType.LESSON, 1),
                    item(lessonId, chapterId, CurriculumItemType.LESSON, 1))));
  }

  @Test
  void positionsAreUniqueAmongSiblingsButCanRepeatUnderDifferentChapters() {
    CurriculumItem chapter = items(curriculumId).get(0);
    CurriculumItem second =
        new CurriculumItem(
            UUID.randomUUID(),
            curriculumId,
            null,
            CurriculumItemType.CHAPTER,
            "probability",
            "Xác suất",
            2,
            null);
    invalid(
        () ->
            platform(
                curriculumId,
                List.of(
                    chapter,
                    new CurriculumItem(
                        second.id(),
                        curriculumId,
                        null,
                        CurriculumItemType.CHAPTER,
                        "probability",
                        "Xác suất",
                        1,
                        null))));
    invalid(
        () ->
            platform(
                curriculumId,
                List.of(
                    chapter,
                    items(curriculumId).get(1),
                    new CurriculumItem(
                        UUID.randomUUID(),
                        curriculumId,
                        chapterId,
                        CurriculumItemType.LESSON,
                        "extrema",
                        "Cực trị",
                        1,
                        null))));
    assertThatCode(
            () ->
                platform(
                    curriculumId,
                    List.of(
                        chapter,
                        second,
                        items(curriculumId).get(1),
                        new CurriculumItem(
                            UUID.randomUUID(),
                            curriculumId,
                            second.id(),
                            CurriculumItemType.LESSON,
                            "event",
                            "Biến cố",
                            1,
                            null))))
        .doesNotThrowAnyException();
  }

  @Test
  void acceptsReplayWithFreshIdsReorderedInputAndNormalizedText() {
    Curriculum original = platform(curriculumId, items(curriculumId));
    UUID retryId = UUID.randomUUID();
    UUID retryChapter = UUID.randomUUID();
    Curriculum retry =
        platform(
            retryId,
            List.of(
                new CurriculumItem(
                    UUID.randomUUID(),
                    retryId,
                    retryChapter,
                    CurriculumItemType.LESSON,
                    "derivative",
                    "Đạo hàm",
                    1,
                    null),
                new CurriculumItem(
                    retryChapter,
                    retryId,
                    null,
                    CurriculumItemType.CHAPTER,
                    " functions ",
                    " Hàm số ",
                    1,
                    null)));
    assertThatCode(() -> original.verifyReplay(retry)).doesNotThrowAnyException();
  }

  @Test
  void rejectsRetryFromDifferentOwnerOrWorkspace() {
    UUID workspace = UUID.randomUUID();
    UUID teacher = UUID.randomUUID();
    Curriculum custom = owned(CurriculumOwnership.TEACHER, workspace, teacher, null);
    invalid(
        () ->
            custom.verifyReplay(
                owned(CurriculumOwnership.TEACHER, UUID.randomUUID(), teacher, null)));
    invalid(
        () ->
            custom.verifyReplay(
                owned(CurriculumOwnership.TEACHER, workspace, UUID.randomUUID(), null)));
    invalid(() -> custom.verifyReplay(platform(curriculumId, items(curriculumId))));
    invalid(() -> custom.verifyReplay(null));
  }

  @Test
  void detectsContentPositionAndProvenanceConflictsWithoutChangingOriginal() {
    Curriculum original = platform(curriculumId, items(curriculumId));
    conflict(
        () -> original.verifyReplay(platform(curriculumId, List.of(items(curriculumId).get(0)))));
    for (CurriculumItem changed :
        List.of(
            new CurriculumItem(
                lessonId,
                curriculumId,
                chapterId,
                CurriculumItemType.LESSON,
                "derivative",
                "Changed",
                1,
                null),
            new CurriculumItem(
                lessonId,
                curriculumId,
                chapterId,
                CurriculumItemType.LESSON,
                "derivative",
                "Đạo hàm",
                2,
                null),
            new CurriculumItem(
                lessonId,
                curriculumId,
                chapterId,
                CurriculumItemType.LESSON,
                "derivative",
                "Đạo hàm",
                1,
                UUID.randomUUID()))) {
      conflict(
          () ->
              original.verifyReplay(
                  platform(curriculumId, List.of(items(curriculumId).get(0), changed))));
    }
    conflict(
        () ->
            original.verifyReplay(
                new Curriculum(
                    curriculumId,
                    subjectId,
                    "math-12",
                    "Toán 12",
                    "12",
                    "2026.1",
                    CurriculumOwnership.PLATFORM,
                    null,
                    null,
                    null,
                    "Other author",
                    "Test source",
                    items(curriculumId))));
    assertThat(original.items()).hasSize(2);
    assertThat(original.items().get(1).position()).isEqualTo(1);
  }

  @Test
  void keepsOriginReferencesAndSnapshotsInput() {
    UUID sourceItem = UUID.randomUUID();
    CurriculumItem copied =
        new CurriculumItem(
            UUID.randomUUID(),
            curriculumId,
            null,
            CurriculumItemType.CHAPTER,
            "copied",
            "Chương sao chép",
            1,
            sourceItem);
    List<CurriculumItem> input = new ArrayList<>(List.of(copied));
    Curriculum curriculum = platform(curriculumId, input);
    input.clear();
    assertThat(curriculum.items()).hasSize(1);
    assertThat(curriculum.items().get(0).sourceItemId()).isEqualTo(sourceItem);
    assertThatThrownBy(() -> curriculum.items().clear())
        .isInstanceOf(UnsupportedOperationException.class);
    invalid(
        () ->
            new CurriculumItem(
                chapterId, curriculumId, null, CurriculumItemType.CHAPTER, "c", "C", 1, chapterId));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"code", "version", "subject", "name", "grade", "author", "source", "origin"})
  void retryRequiresTheSameIdentityAndMetadata(String changed) {
    Curriculum original = platform(curriculumId, items(curriculumId));
    Curriculum incoming =
        new Curriculum(
            curriculumId,
            changed.equals("subject") ? UUID.randomUUID() : subjectId,
            changed.equals("code") ? "other" : "math-12",
            changed.equals("name") ? "Other" : "Toán 12",
            changed.equals("grade") ? "11" : "12",
            changed.equals("version") ? "2026.2" : "2026.1",
            CurriculumOwnership.PLATFORM,
            null,
            null,
            changed.equals("origin") ? UUID.randomUUID() : null,
            changed.equals("author") ? "Other" : "Test author",
            changed.equals("source") ? "Other" : "Test source",
            items(curriculumId));
    if (changed.equals("code") || changed.equals("version")) {
      invalid(() -> original.verifyReplay(incoming));
    } else {
      conflict(() -> original.verifyReplay(incoming));
    }
  }

  @Test
  void movingALessonToAnotherChapterIsAContentConflict() {
    UUID secondChapterId = UUID.randomUUID();
    CurriculumItem firstChapter = items(curriculumId).get(0);
    CurriculumItem secondChapter =
        new CurriculumItem(
            secondChapterId,
            curriculumId,
            null,
            CurriculumItemType.CHAPTER,
            "probability",
            "Xác suất",
            2,
            null);
    Curriculum original =
        platform(curriculumId, List.of(firstChapter, secondChapter, items(curriculumId).get(1)));
    Curriculum incoming =
        platform(
            curriculumId,
            List.of(
                firstChapter,
                secondChapter,
                new CurriculumItem(
                    lessonId,
                    curriculumId,
                    secondChapterId,
                    CurriculumItemType.LESSON,
                    "derivative",
                    "Đạo hàm",
                    1,
                    null)));
    conflict(() -> original.verifyReplay(incoming));
  }

  private List<CurriculumItem> items(UUID id) {
    return List.of(
        new CurriculumItem(
            chapterId, id, null, CurriculumItemType.CHAPTER, "functions", "Hàm số", 1, null),
        new CurriculumItem(
            lessonId, id, chapterId, CurriculumItemType.LESSON, "derivative", "Đạo hàm", 1, null));
  }

  private CurriculumItem item(UUID id, UUID parent, CurriculumItemType type, int position) {
    return new CurriculumItem(
        id, curriculumId, parent, type, id.toString(), "Test item", position, null);
  }

  private Curriculum platform(UUID id, List<CurriculumItem> items) {
    return new Curriculum(
        id,
        subjectId,
        " math-12 ",
        " Toán 12 ",
        "12",
        "2026.1",
        CurriculumOwnership.PLATFORM,
        null,
        null,
        null,
        "Test author",
        "Test source",
        items);
  }

  private Curriculum owned(
      CurriculumOwnership ownership, UUID workspace, UUID teacher, UUID source) {
    return new Curriculum(
        curriculumId,
        subjectId,
        "math-12",
        "Toán 12",
        "12",
        "2026.1",
        ownership,
        workspace,
        teacher,
        source,
        "Test author",
        "Test source",
        items(curriculumId));
  }

  private void invalid(ThrowingCallable action) {
    assertThatThrownBy(action).isInstanceOf(InvalidCurriculumException.class);
  }

  private void conflict(ThrowingCallable action) {
    assertThatThrownBy(action).isInstanceOf(CurriculumVersionConflictException.class);
  }
}
