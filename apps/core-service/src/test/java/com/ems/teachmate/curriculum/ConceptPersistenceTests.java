package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.curriculum.application.port.out.ConceptStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.port.out.TopicStore;
import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.ConceptStatus;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

class ConceptPersistenceTests extends CurriculumPersistenceTestSupport {
  @Autowired SubjectStore subjects;

  @Autowired TopicStore topics;

  @Autowired ConceptStore concepts;

  private TenantContext teacher;
  private Topic lesson;
  private Topic otherLesson;

  @BeforeEach
  void createLessons() {
    teacher = newTeacherWorkspace();
    Subject math =
        subjects.create(
            teacher,
            Subject.create(teacher.tenantId(), "Toán", "Lớp 10", null, teacher.accountId(), NOW));
    Topic chapter =
        topics.create(teacher, Topic.createChapter(math, "Chương 1", 0, teacher.accountId(), NOW));
    lesson = topics.create(teacher, Topic.createLesson(chapter, "Bài 1", 0, author(), NOW));
    otherLesson = topics.create(teacher, Topic.createLesson(chapter, "Bài 2", 1, author(), NOW));
  }

  @Test
  void storesConceptsOfALessonInStableOrderWithinTheWorkspace() {
    Concept second = concepts.create(teacher, concept(lesson, "Mệnh đề kéo theo", 1));
    Concept first = concepts.create(teacher, concept(lesson, "Mệnh đề phủ định", 0));

    assertThat(concepts.findByLesson(teacher, lesson.id())).containsExactly(first, second);
    assertThat(concepts.findById(teacher, first.id())).contains(first);

    TenantContext other = newTeacherWorkspace();
    assertThat(concepts.findById(other, first.id())).isEmpty();
    assertThat(concepts.findByLesson(other, lesson.id())).isEmpty();
  }

  @Test
  void storesArchivedConceptsInTheTreeAndRestoresThemWithTheSameId() {
    Concept active = concepts.create(teacher, concept(lesson, "Mệnh đề", 0));
    Concept archived = concepts.save(teacher, active.archive(NOW));

    assertThat(archived.status()).isEqualTo(ConceptStatus.ARCHIVED);
    assertThat(concepts.findById(teacher, active.id())).contains(archived);
    assertThat(concepts.findByLesson(teacher, lesson.id())).containsExactly(archived);
    assertThat(concepts.findBySubject(teacher, lesson.subjectId())).containsExactly(archived);
    TenantContext other = newTeacherWorkspace();
    assertThat(concepts.findById(other, archived.id())).isEmpty();
    assertThat(concepts.findBySubject(other, lesson.subjectId())).isEmpty();

    Concept reordered = concepts.save(teacher, archived.withSortOrder(2, NOW));
    assertThat(reordered.status()).isEqualTo(ConceptStatus.ARCHIVED);
    assertThat(reordered.sortOrder()).isEqualTo(2);
    Concept restored = concepts.save(teacher, reordered.restore(NOW));
    assertThat(restored.status()).isEqualTo(ConceptStatus.ACTIVE);
    assertThat(restored.id()).isEqualTo(active.id());
    assertThat(concepts.findById(teacher, active.id())).contains(restored);
  }

  @Test
  void allowsReusingAnArchivedNameButRejectsRestoringItWhileTheNameIsActive() {
    Concept archived = concepts.create(teacher, concept(lesson, "Mệnh đề", 0).archive(NOW));
    Concept replacement = concepts.create(teacher, concept(lesson, "MỆNH ĐỀ", 1));

    assertThat(replacement.status()).isEqualTo(ConceptStatus.ACTIVE);
    assertThatThrownBy(() -> concepts.save(teacher, archived.restore(NOW)))
        .isInstanceOfSatisfying(
            InvalidCurriculumDataException.class,
            exception -> {
              assertThat(exception.errorCode()).isEqualTo(CurriculumErrorCode.NAME_DUPLICATE);
              assertThat(exception.field()).isEqualTo("/name");
            });
    assertThat(concepts.findById(teacher, archived.id())).contains(archived);
    concepts.save(teacher, replacement.archive(NOW));
    assertThat(concepts.save(teacher, archived.restore(NOW)).status())
        .isEqualTo(ConceptStatus.ACTIVE);
  }

  @Test
  void defaultsLegacyInsertsToActiveAndRejectsInvalidStatuses() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO curriculum.concepts "
            + "(id, workspace_id, subject_id, topic_id, name, sort_order, created_by) "
            + "VALUES (?, ?, ?, ?, 'Legacy concept', 0, ?)",
        id,
        teacher.tenantId(),
        lesson.subjectId(),
        lesson.id(),
        author());

    assertThat(concepts.findById(teacher, id))
        .get()
        .extracting(Concept::status)
        .isEqualTo(ConceptStatus.ACTIVE);
    for (String status : new String[] {null, "DELETED"}) {
      assertThatThrownBy(
              () ->
                  jdbc.update("UPDATE curriculum.concepts SET status = ? WHERE id = ?", status, id))
          .isInstanceOf(DataIntegrityViolationException.class);
    }
  }

  @Test
  void rejectsDuplicateNamesInALessonButAllowsThemInAnotherLesson() {
    concepts.create(teacher, concept(lesson, "Mệnh đề", 0));

    assertThatThrownBy(() -> concepts.create(teacher, concept(lesson, "MỆNH ĐỀ", 1)))
        .isInstanceOfSatisfying(
            InvalidCurriculumDataException.class,
            exception ->
                assertThat(exception.errorCode()).isEqualTo(CurriculumErrorCode.NAME_DUPLICATE));
    assertThat(concepts.create(teacher, concept(otherLesson, "Mệnh đề", 0))).isNotNull();
  }

  @Test
  void savesReorderedAndMovedConceptsTogether() {
    Concept first = concepts.create(teacher, concept(lesson, "Mệnh đề", 0));
    Concept second = concepts.create(teacher, concept(lesson, "Tập hợp", 1));

    concepts.saveAll(teacher, List.of(second.withSortOrder(0, NOW), first.withSortOrder(1, NOW)));
    assertThat(concepts.findByLesson(teacher, lesson.id()))
        .extracting(Concept::name)
        .containsExactly("Tập hợp", "Mệnh đề");

    concepts.save(teacher, first.moveTo(otherLesson, 0, NOW));
    assertThat(concepts.findByLesson(teacher, otherLesson.id()))
        .extracting(Concept::id)
        .containsExactly(first.id());
  }

  @Test
  void rejectsDeletingAConceptThatIsStillReferenced() {
    Concept referenced = concepts.create(teacher, concept(lesson, "Mệnh đề", 0));
    Concept unused = concepts.create(teacher, concept(lesson, "Tập hợp", 1));
    // Stands in for question mappings (TM-45), which will reference concepts the same way.
    String table = "curriculum.test_concept_refs_" + UUID.randomUUID().toString().replace("-", "");
    jdbc.execute("CREATE TABLE " + table + " (concept_id UUID REFERENCES curriculum.concepts(id))");
    try {
      jdbc.update("INSERT INTO " + table + " VALUES (?)", referenced.id());

      assertThatThrownBy(() -> concepts.delete(teacher, referenced))
          .isInstanceOfSatisfying(
              CurriculumConflictException.class,
              exception ->
                  assertThat(exception.errorCode()).isEqualTo(CurriculumErrorCode.CONCEPT_IN_USE));
      concepts.delete(teacher, unused);
      assertThat(concepts.findByLesson(teacher, lesson.id())).containsExactly(referenced);
    } finally {
      jdbc.execute("DROP TABLE " + table);
    }
  }

  private Concept concept(Topic target, String name, int sortOrder) {
    return Concept.create(target, name, null, sortOrder, author(), NOW);
  }

  private UUID author() {
    return teacher.accountId();
  }
}
