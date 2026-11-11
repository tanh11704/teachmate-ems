package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.curriculum.application.port.out.ConceptStore;
import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.questionbank.application.port.out.QuestionStore;
import com.ems.teachmate.questionbank.domain.exception.InvalidQuestionConceptSelectionException;
import com.ems.teachmate.questionbank.domain.exception.InvalidQuestionConceptsException;
import com.ems.teachmate.questionbank.domain.model.CognitiveLevel;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionConceptMapping;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.questionbank.domain.model.QuestionVisibility;
import com.ems.teachmate.questionbank.domain.service.QuestionReadinessPolicy;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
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
class QuestionConceptMappingTests {
  private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MICROS);
  @Autowired QuestionStore questions;
  @Autowired ConceptStore concepts;
  @Autowired JdbcTemplate jdbc;
  private TenantContext teacher;
  private UUID first;
  private UUID second;

  @BeforeEach
  void createConcepts() {
    teacher = new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test");
    jdbc.update(
        "INSERT INTO identity.accounts (id, email, password_hash) VALUES (?, ?, 'test-hash')",
        teacher.accountId(),
        "mapping-" + teacher.accountId() + "@example.test");
    jdbc.update(
        "INSERT INTO organization.workspaces (id, name, type) VALUES (?, 'Mapping', 'PERSONAL')",
        teacher.tenantId());
    UUID subject = UUID.randomUUID();
    UUID chapter = UUID.randomUUID();
    UUID lesson = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO curriculum.subjects (id, workspace_id, name, grade_level, status, created_by)
        VALUES (?, ?, 'Toán', '12', 'ACTIVE', ?)
        """,
        subject,
        teacher.tenantId(),
        teacher.accountId());
    jdbc.update(
        """
        INSERT INTO curriculum.topics
          (id, workspace_id, subject_id, parent_id, kind, name, sort_order, created_by)
        VALUES (?, ?, ?, NULL, 'CHAPTER', 'Chương', 0, ?), (?, ?, ?, ?, 'LESSON', 'Bài', 0, ?)
        """,
        chapter,
        teacher.tenantId(),
        subject,
        teacher.accountId(),
        lesson,
        teacher.tenantId(),
        subject,
        chapter,
        teacher.accountId());
    first = UUID.randomUUID();
    second = UUID.randomUUID();
    for (UUID concept : List.of(first, second))
      jdbc.update(
          """
          INSERT INTO curriculum.concepts
            (id, workspace_id, subject_id, topic_id, name, sort_order, created_by)
          VALUES (?, ?, ?, ?, ?, 0, ?)
          """,
          concept,
          teacher.tenantId(),
          subject,
          lesson,
          "Concept " + concept,
          teacher.accountId());
  }

  @Test
  void rejectsDuplicateConceptsSeveralPrimariesAndMoreThanTwelveMappings() {
    List<QuestionConceptMapping> twelve =
        IntStream.range(0, 12)
            .mapToObj(index -> new QuestionConceptMapping(UUID.randomUUID(), index == 0))
            .toList();
    List<QuestionConceptMapping> thirteen =
        IntStream.range(0, 13)
            .mapToObj(index -> new QuestionConceptMapping(UUID.randomUUID(), false))
            .toList();

    assertThat(QuestionReadinessPolicy.missingFields(question(twelve))).isEmpty();
    assertThat(QuestionReadinessPolicy.missingFields(question(List.of())))
        .containsExactly("/concepts");
    for (List<QuestionConceptMapping> invalid :
        List.of(
            thirteen,
            List.of(
                new QuestionConceptMapping(first, true), new QuestionConceptMapping(first, false)),
            List.of(
                new QuestionConceptMapping(first, true), new QuestionConceptMapping(second, true))))
      assertThatThrownBy(() -> question(invalid))
          .isInstanceOf(InvalidQuestionConceptsException.class);
  }

  @Test
  void savesReloadsAndReplacesMappingsIncludingThePrimaryConcept() {
    Question saved =
        questions.save(
            question(
                List.of(
                    new QuestionConceptMapping(first, true),
                    new QuestionConceptMapping(second, false))));
    assertThat(reload(saved).conceptMappings())
        .containsExactlyInAnyOrder(
            new QuestionConceptMapping(first, true), new QuestionConceptMapping(second, false));

    // Moving the primary flag must not trip the one-primary-per-question unique index.
    questions.save(
        question(
            saved.id(),
            List.of(
                new QuestionConceptMapping(first, false),
                new QuestionConceptMapping(second, true))));
    assertThat(reload(saved).conceptMappings())
        .containsExactlyInAnyOrder(
            new QuestionConceptMapping(first, false), new QuestionConceptMapping(second, true));
  }

  @Test
  void mappedConceptCannotBeDeletedUntilItsQuestionIsDeleted() {
    Question saved = questions.save(question(List.of(new QuestionConceptMapping(first, false))));
    Concept concept = concepts.findById(teacher, first).orElseThrow();

    assertThatThrownBy(() -> concepts.delete(teacher, concept))
        .isInstanceOfSatisfying(
            CurriculumConflictException.class,
            exception ->
                assertThat(exception.errorCode()).isEqualTo(CurriculumErrorCode.CONCEPT_IN_USE));
    auditDeletion(saved);
    questions.delete(saved);
    concepts.delete(teacher, concept);
    assertThat(concepts.findById(teacher, first)).isEmpty();
  }

  @Test
  void conceptThatVanishedBeforeTheSaveIsReportedAsAnInvalidSelection() {
    assertThatThrownBy(
            () ->
                questions.save(
                    question(List.of(new QuestionConceptMapping(UUID.randomUUID(), false)))))
        .isInstanceOfSatisfying(
            InvalidQuestionConceptSelectionException.class,
            exception -> assertThat(exception.fields()).containsExactly("/conceptIds"));
  }

  @Test
  void deletingTheWorkspaceRemovesQuestionsAndTheirMappedConceptsTogether() {
    auditDeletion(questions.save(question(List.of(new QuestionConceptMapping(first, true)))));

    jdbc.update("DELETE FROM organization.workspaces WHERE id = ?", teacher.tenantId());

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM questionbank.question_concept_mappings WHERE concept_id = ?",
                Integer.class,
                first))
        .isZero();
  }

  /** The schema rejects deleting a question that has no deletion audit row. */
  private void auditDeletion(Question question) {
    jdbc.update(
        """
        INSERT INTO questionbank.question_deletions
          (question_id, workspace_id, actor_id, deleted_at, last_version)
        VALUES (?, ?, ?, now(), ?)
        """,
        question.id(),
        question.workspaceId(),
        question.authorId(),
        question.version());
  }

  private Question reload(Question question) {
    return questions.findById(teacher.tenantId(), question.id()).orElseThrow();
  }

  private Question question(List<QuestionConceptMapping> mappings) {
    return question(UUID.randomUUID(), mappings);
  }

  private Question question(UUID id, List<QuestionConceptMapping> mappings) {
    return new Question(
        id,
        teacher.tenantId(),
        teacher.accountId(),
        "Nội dung",
        QuestionType.ESSAY,
        List.of(),
        null,
        null,
        "Hướng dẫn",
        "Toán",
        60,
        CognitiveLevel.VAN_DUNG,
        QuestionLifecycle.READY,
        QuestionVisibility.PRIVATE,
        null,
        null,
        null,
        null,
        null,
        null,
        1,
        List.of(),
        mappings,
        NOW,
        NOW);
  }
}
