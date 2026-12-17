package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;

import com.ems.teachmate.curriculum.application.port.out.ConceptPrerequisiteStore;
import com.ems.teachmate.curriculum.application.port.out.ConceptStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.port.out.TopicStore;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.ConceptPrerequisite;
import com.ems.teachmate.curriculum.domain.model.PlatformWorkspace;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.sql.Timestamp;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

@Transactional
class ConceptPrerequisitePersistenceTests extends CurriculumPersistenceTestSupport {
  @Autowired ConceptPrerequisiteStore edges;
  @Autowired ConceptStore concepts;
  @Autowired SubjectStore subjects;
  @Autowired TopicStore topics;
  private TenantContext tenant;
  private Concept a;
  private Concept b;
  private Concept c;
  private Concept d;

  @BeforeEach
  void tree() {
    tenant = newTeacherWorkspace();
    Subject subject =
        subjects.create(
            tenant, Subject.create(tenant.tenantId(), "Toán", "11", null, tenant.accountId(), NOW));
    Topic chapter =
        topics.create(tenant, Topic.createChapter(subject, "Chương", 0, tenant.accountId(), NOW));
    Topic lesson =
        topics.create(tenant, Topic.createLesson(chapter, "Bài", 0, tenant.accountId(), NOW));
    a = concepts.create(tenant, Concept.create(lesson, "A", null, 0, tenant.accountId(), NOW));
    b = concepts.create(tenant, Concept.create(lesson, "B", null, 1, tenant.accountId(), NOW));
    c = concepts.create(tenant, Concept.create(lesson, "C", null, 2, tenant.accountId(), NOW));
    d = concepts.create(tenant, Concept.create(lesson, "D", null, 3, tenant.accountId(), NOW));
  }

  private ConceptPrerequisite edge(Concept from, Concept to) {
    return new ConceptPrerequisite(
        tenant.tenantId(),
        to.subjectId(),
        from.subjectId(),
        from.id(),
        to.id(),
        tenant.accountId(),
        NOW);
  }

  @Test
  void addsCountsAndRemovesOnlyWithinWorkspace() {
    edges.add(tenant, edge(a, b));
    TenantContext other = newTeacherWorkspace();
    assertThat(edges.exists(tenant, a.id(), b.id())).isTrue();
    assertThat(edges.countPrerequisites(tenant, b.id())).isEqualTo(1);
    assertThat(edges.exists(other, a.id(), b.id())).isFalse();
    assertThat(edges.countPrerequisites(other, b.id())).isZero();
    assertThat(edges.leadsTo(other, a.id(), b.id())).isFalse();
    assertThatThrownBy(() -> edges.add(other, edge(b, a)))
        .isInstanceOf(CurriculumAccessDeniedException.class);
    edges.remove(other, a.id(), b.id());
    assertThat(edges.exists(tenant, a.id(), b.id())).isTrue();
    edges.remove(tenant, a.id(), b.id());
    assertThat(edges.exists(tenant, a.id(), b.id())).isFalse();
    assertThat(edges.countPrerequisites(tenant, b.id())).isZero();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "platformWorkspace",
        "wrongWorkspace",
        "wrongSubject",
        "unknownPlatformId",
        "duplicate"
      })
  void enforcesPlatformPrerequisiteConstraintsOnInsert(String violation) {
    TenantContext platform =
        new TenantContext(PlatformWorkspace.ID, PlatformWorkspace.SYSTEM_ACCOUNT_ID, "test");
    Concept prerequisite = otherConcept(platform, "Toán chuẩn");
    Concept otherSubjectConcept = otherConcept(tenant, "Vật lí");
    UUID workspaceId = tenant.tenantId();
    UUID subjectId = b.subjectId();
    UUID conceptId = b.id();
    UUID prerequisiteId = prerequisite.id();
    String constraint;
    switch (violation) {
      case "platformWorkspace" -> {
        Concept dependent = otherConcept(platform, "Toán chuẩn khác");
        workspaceId = PlatformWorkspace.ID;
        subjectId = dependent.subjectId();
        conceptId = dependent.id();
        constraint = "chk_platform_prerequisites_teacher_workspace";
      }
      case "wrongWorkspace" -> {
        workspaceId = newTeacherWorkspace().tenantId();
        constraint = "fk_platform_prerequisites_dependent";
      }
      case "wrongSubject" -> {
        subjectId = otherSubjectConcept.subjectId();
        constraint = "fk_platform_prerequisites_dependent";
      }
      case "unknownPlatformId" -> {
        prerequisiteId = UUID.randomUUID();
        constraint = "fk_platform_prerequisites_platform_concept";
      }
      case "duplicate" -> {
        insertPlatformEdge(workspaceId, subjectId, conceptId, prerequisiteId);
        constraint = "pk_concept_platform_prerequisites";
      }
      default -> throw new AssertionError(violation);
    }
    UUID invalidWorkspace = workspaceId;
    UUID invalidSubject = subjectId;
    UUID invalidConcept = conceptId;
    UUID invalidPrerequisite = prerequisiteId;
    assertThatThrownBy(
            () ->
                insertPlatformEdge(
                    invalidWorkspace, invalidSubject, invalidConcept, invalidPrerequisite))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(constraint);
  }

  @Test
  void platformLinksAreScopedToAuthorWorkspaceAndCascadeOnItsDeletion() {
    TenantContext platform =
        new TenantContext(PlatformWorkspace.ID, PlatformWorkspace.SYSTEM_ACCOUNT_ID, "test");
    TenantContext other = newTeacherWorkspace();
    Concept prerequisite = otherConcept(platform, "Toán chuẩn");
    insertPlatformEdge(tenant.tenantId(), b.subjectId(), b.id(), prerequisite.id());

    assertThat(edges.countPrerequisites(tenant, b.id())).isEqualTo(1);
    assertThat(edges.countPrerequisites(other, b.id())).isZero();

    jdbc.update("DELETE FROM organization.workspaces WHERE id = ?", tenant.tenantId());
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM curriculum.concept_platform_prerequisites WHERE workspace_id = ?",
                Integer.class,
                tenant.tenantId()))
        .isZero();
  }

  private void insertPlatformEdge(
      UUID workspaceId, UUID subjectId, UUID conceptId, UUID prerequisiteId) {
    jdbc.update(
        """
        INSERT INTO curriculum.concept_platform_prerequisites
          (workspace_id, subject_id, concept_id, platform_concept_id, created_by, created_at)
        VALUES (?, ?, ?, ?, ?, ?)
        """,
        workspaceId,
        subjectId,
        conceptId,
        prerequisiteId,
        tenant.accountId(),
        Timestamp.from(NOW));
  }

  @Test
  void followsThreeEdgesAndTerminatesEvenWithAManuallyInsertedCycle() {
    edges.add(tenant, edge(a, b));
    edges.add(tenant, edge(b, c));
    edges.add(tenant, edge(c, d));
    assertThat(edges.leadsTo(tenant, a.id(), d.id())).isTrue();
    assertThat(edges.leadsTo(tenant, d.id(), a.id())).isFalse();
    jdbc.update("SET LOCAL statement_timeout = '3s'");
    jdbc.update(
        """
        INSERT INTO curriculum.concept_prerequisites
        (workspace_id, subject_id, prerequisite_subject_id, prerequisite_id, concept_id, created_by, created_at)
        VALUES (?, ?, ?, ?, ?, ?, ?)
        """,
        tenant.tenantId(),
        a.subjectId(),
        c.subjectId(),
        c.id(),
        a.id(),
        tenant.accountId(),
        Timestamp.from(NOW));
    assertThat(edges.leadsTo(tenant, c.id(), b.id())).isTrue();
    assertThat(edges.leadsTo(tenant, a.id(), UUID.randomUUID())).isFalse();
    assertThat(edges.chain(tenant, a.id(), false, 10))
        .extracting(item -> item.concept().id(), item -> item.depth())
        .containsExactly(tuple(b.id(), 1), tuple(c.id(), 2), tuple(d.id(), 3));
  }

  private Concept otherConcept(TenantContext scope, String name) {
    Subject subject =
        subjects.create(
            scope, Subject.create(scope.tenantId(), name, "10", null, scope.accountId(), NOW));
    Topic chapter =
        topics.create(scope, Topic.createChapter(subject, "Chương", 0, scope.accountId(), NOW));
    Topic lesson =
        topics.create(scope, Topic.createLesson(chapter, "Bài", 0, scope.accountId(), NOW));
    return concepts.create(scope, Concept.create(lesson, name, null, 0, scope.accountId(), NOW));
  }

  @Test
  void acceptsCrossSubjectEdge() {
    Concept other = otherConcept(tenant, "Lý");
    edges.add(tenant, edge(a, other));
    assertThat(edges.exists(tenant, a.id(), other.id())).isTrue();
    assertThat(edges.chain(tenant, other.id(), true, 1))
        .singleElement()
        .satisfies(
            item -> {
              assertThat(item.concept().id()).isEqualTo(a.id());
              assertThat(item.concept().subjectId()).isEqualTo(a.subjectId());
              assertThat(item.concept().subjectName()).isEqualTo("Toán");
              assertThat(item.concept().subjectGradeLevel()).isEqualTo("11");
              assertThat(item.concept().subjectStatus()).isEqualTo("ACTIVE");
            });
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void databaseRejectsMismatchedPrerequisiteSubjectOrWorkspace(boolean foreignWorkspace) {
    Concept other = otherConcept(foreignWorkspace ? newTeacherWorkspace() : tenant, "Lý");
    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
        INSERT INTO curriculum.concept_prerequisites
        (workspace_id, subject_id, prerequisite_subject_id, prerequisite_id, concept_id, created_by, created_at)
        VALUES (?, ?, ?, ?, ?, ?, ?)
        """,
                    tenant.tenantId(),
                    b.subjectId(),
                    other.subjectId(),
                    foreignWorkspace ? other.id() : a.id(),
                    b.id(),
                    tenant.accountId(),
                    Timestamp.from(NOW)))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasStackTraceContaining("fk_concept_prerequisites_prerequisite");
  }

  @Test
  void chainAndLeadsToCrossSubjectsTerminateAndReturnShortestDepth() {
    Concept other = otherConcept(tenant, "Lý");
    edges.add(tenant, edge(a, other));
    edges.add(tenant, edge(other, c));
    edges.add(tenant, edge(a, c));
    edges.add(tenant, edge(c, d));
    jdbc.update("SET LOCAL statement_timeout = '3s'");
    // Bypass service cycle detection to verify defensive query termination.
    edges.add(tenant, edge(c, a));
    assertThat(edges.leadsTo(tenant, a.id(), d.id())).isTrue();
    assertThat(edges.leadsTo(tenant, a.id(), UUID.randomUUID())).isFalse();
    assertThat(edges.chain(tenant, a.id(), false, 10))
        .extracting(item -> item.concept().id(), item -> item.depth())
        .containsExactlyInAnyOrder(tuple(other.id(), 1), tuple(c.id(), 1), tuple(d.id(), 2));
    assertThat(edges.chain(tenant, c.id(), true, 10))
        .extracting(item -> item.concept().id(), item -> item.depth())
        .containsExactlyInAnyOrder(tuple(a.id(), 1), tuple(other.id(), 1));
    subjects.save(tenant, subjects.findById(tenant, other.subjectId()).orElseThrow().archive(NOW));
    assertThat(edges.chain(tenant, c.id(), true, 10))
        .filteredOn(item -> item.concept().id().equals(other.id()))
        .singleElement()
        .satisfies(item -> assertThat(item.concept().subjectStatus()).isEqualTo("ARCHIVED"));
  }

  @Test
  void referencedCrossSubjectConceptCannotBeDeleted() {
    Concept other = otherConcept(tenant, "Lý");
    edges.add(tenant, edge(a, other));
    assertThatThrownBy(() -> concepts.delete(tenant, a))
        .isInstanceOfSatisfying(
            CurriculumConflictException.class,
            exception ->
                assertThat(exception.errorCode()).isEqualTo(CurriculumErrorCode.CONCEPT_IN_USE));
  }

  @Test
  void referencedConceptCannotBeDeleted() {
    edges.add(tenant, edge(a, b));
    assertThatThrownBy(() -> concepts.delete(tenant, a))
        .isInstanceOfSatisfying(
            CurriculumConflictException.class,
            exception ->
                assertThat(exception.errorCode()).isEqualTo(CurriculumErrorCode.CONCEPT_IN_USE));
  }

  @Test
  void workspaceDeletionCascadesThroughConceptsAndEdges() {
    Concept other = otherConcept(tenant, "Lý");
    edges.add(tenant, edge(a, other));
    jdbc.update("DELETE FROM organization.workspaces WHERE id = ?", tenant.tenantId());
    assertThat(edges.countPrerequisites(tenant, other.id())).isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM curriculum.concept_prerequisites WHERE workspace_id = ?",
                Integer.class,
                tenant.tenantId()))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM curriculum.concepts WHERE workspace_id = ?",
                Integer.class,
                tenant.tenantId()))
        .isZero();
  }
}
