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
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.sql.Timestamp;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
        tenant.tenantId(), from.subjectId(), from.id(), to.id(), tenant.accountId(), NOW);
  }

  @Test
  void addsCountsAndRemovesOnlyWithinWorkspaceAndSubject() {
    edges.add(tenant, edge(a, b));
    TenantContext other = newTeacherWorkspace();
    Subject otherSubject =
        subjects.create(
            tenant, Subject.create(tenant.tenantId(), "Lý", "11", null, tenant.accountId(), NOW));
    assertThat(edges.exists(tenant, a.subjectId(), a.id(), b.id())).isTrue();
    assertThat(edges.countPrerequisites(tenant, a.subjectId(), b.id())).isEqualTo(1);
    assertThat(edges.exists(other, a.subjectId(), a.id(), b.id())).isFalse();
    assertThat(edges.exists(tenant, otherSubject.id(), a.id(), b.id())).isFalse();
    assertThat(edges.countPrerequisites(other, a.subjectId(), b.id())).isZero();
    assertThat(edges.countPrerequisites(tenant, otherSubject.id(), b.id())).isZero();
    assertThat(edges.leadsTo(other, a.subjectId(), a.id(), b.id())).isFalse();
    assertThat(edges.leadsTo(tenant, otherSubject.id(), a.id(), b.id())).isFalse();
    assertThatThrownBy(() -> edges.add(other, edge(b, a)))
        .isInstanceOf(CurriculumAccessDeniedException.class);
    edges.remove(other, a.subjectId(), a.id(), b.id());
    edges.remove(tenant, otherSubject.id(), a.id(), b.id());
    assertThat(edges.exists(tenant, a.subjectId(), a.id(), b.id())).isTrue();
    edges.remove(tenant, a.subjectId(), a.id(), b.id());
    assertThat(edges.exists(tenant, a.subjectId(), a.id(), b.id())).isFalse();
    assertThat(edges.countPrerequisites(tenant, a.subjectId(), b.id())).isZero();
  }

  @Test
  void followsThreeEdgesAndTerminatesEvenWithAManuallyInsertedCycle() {
    edges.add(tenant, edge(a, b));
    edges.add(tenant, edge(b, c));
    edges.add(tenant, edge(c, d));
    assertThat(edges.leadsTo(tenant, a.subjectId(), a.id(), d.id())).isTrue();
    assertThat(edges.leadsTo(tenant, a.subjectId(), d.id(), a.id())).isFalse();
    jdbc.update("SET LOCAL statement_timeout = '3s'");
    jdbc.update(
        """
        INSERT INTO curriculum.concept_prerequisites
        (workspace_id, subject_id, prerequisite_id, concept_id, created_by, created_at)
        VALUES (?, ?, ?, ?, ?, ?)
        """,
        tenant.tenantId(),
        a.subjectId(),
        c.id(),
        a.id(),
        tenant.accountId(),
        Timestamp.from(NOW));
    assertThat(edges.leadsTo(tenant, a.subjectId(), c.id(), b.id())).isTrue();
    assertThat(edges.leadsTo(tenant, a.subjectId(), a.id(), UUID.randomUUID())).isFalse();
    assertThat(edges.chain(tenant, a.subjectId(), a.id(), false, 10))
        .extracting(item -> item.concept().id(), item -> item.depth())
        .containsExactly(tuple(b.id(), 1), tuple(c.id(), 2), tuple(d.id(), 3));
  }

  @Test
  void databaseRejectsAnEdgeWithTheWrongSubject() {
    Subject otherSubject =
        subjects.create(
            tenant, Subject.create(tenant.tenantId(), "Lý", "11", null, tenant.accountId(), NOW));
    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
        INSERT INTO curriculum.concept_prerequisites
        (workspace_id, subject_id, prerequisite_id, concept_id, created_by, created_at)
        VALUES (?, ?, ?, ?, ?, ?)
        """,
                    tenant.tenantId(),
                    otherSubject.id(),
                    a.id(),
                    b.id(),
                    tenant.accountId(),
                    Timestamp.from(NOW)))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasStackTraceContaining("fk_concept_prerequisites_prerequisite");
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
    edges.add(tenant, edge(a, b));
    jdbc.update("DELETE FROM organization.workspaces WHERE id = ?", tenant.tenantId());
    assertThat(edges.countPrerequisites(tenant, a.subjectId(), b.id())).isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM curriculum.concepts WHERE workspace_id = ?",
                Integer.class,
                tenant.tenantId()))
        .isZero();
  }
}
