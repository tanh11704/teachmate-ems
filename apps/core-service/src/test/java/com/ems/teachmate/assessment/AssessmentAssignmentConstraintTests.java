package com.ems.teachmate.assessment;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.assessment.domain.exception.AssignmentRecipientsException;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.adapter.JpaAssessmentAssignmentStore;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.mapper.AssessmentAssignmentMapper;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.persistence.*;
import java.lang.reflect.Proxy;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.dao.DataIntegrityViolationException;

class AssessmentAssignmentConstraintTests {
  @Test
  void translatesNamedRecipientConstraintThroughJpaAndSpringWrappers() {
    for (AssignmentTargetType target : AssignmentTargetType.values()) {
      AssessmentAssignment assignment = assignment(target);
      ConstraintViolationException constraint =
          new ConstraintViolationException(
              "synthetic duplicate",
              new SQLException("synthetic unique violation", "23505"),
              "insert",
              "assignment_unique_recipient");
      for (RuntimeException failure :
          List.of(
              new PersistenceException(constraint),
              new DataIntegrityViolationException("synthetic wrapper", constraint))) {
        JpaAssessmentAssignmentStore store = store(failure);
        assertThatThrownBy(() -> store.save(tenant(assignment), assignment))
            .isInstanceOfSatisfying(
                AssignmentRecipientsException.class,
                error -> {
                  assertThat(error.code()).isEqualTo("ASSIGNMENT_DUPLICATE_RECIPIENT");
                  assertThat(error.duplicateEnrollmentIds())
                      .containsExactly(assignment.recipients().getFirst().enrollmentId());
                  assertThat(error.fields())
                      .containsExactly(
                          target == AssignmentTargetType.CLASSROOM
                              ? "classroomId"
                              : "enrollmentIds/0");
                });
      }
    }
  }

  @Test
  void unrelatedConstraintIsNotMisreportedAsDuplicateRecipient() {
    AssessmentAssignment assignment = assignment(AssignmentTargetType.STUDENTS);
    PersistenceException failure =
        new PersistenceException(
            new ConstraintViolationException(
                "synthetic unrelated",
                new SQLException("synthetic foreign key violation", "23503"),
                "insert",
                "unrelated_foreign_key"));
    assertThatThrownBy(() -> store(failure).save(tenant(assignment), assignment)).isSameAs(failure);
  }

  private TenantContext tenant(AssessmentAssignment a) {
    return new TenantContext(a.workspaceId(), a.assignedBy(), "constraint-regression");
  }

  private AssessmentAssignment assignment(AssignmentTargetType target) {
    Instant now = Instant.parse("2026-11-26T01:00:00Z");
    return new AssessmentAssignment(
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        AssignmentKind.STANDARD,
        target,
        target == AssignmentTargetType.GROUP ? "Nhóm kiểm tra" : null,
        now,
        now.plusSeconds(60),
        List.of(new AssessmentAssignment.Recipient(UUID.randomUUID(), UUID.randomUUID())),
        List.of(),
        null,
        null,
        UUID.randomUUID(),
        now);
  }

  private JpaAssessmentAssignmentStore store(RuntimeException failure) {
    EntityManager em =
        (EntityManager)
            Proxy.newProxyInstance(
                EntityManager.class.getClassLoader(),
                new Class<?>[] {EntityManager.class},
                (proxy, method, args) -> {
                  if (method.getName().equals("persist")) return null;
                  if (method.getName().equals("flush")) throw failure;
                  throw new AssertionError("Unexpected persistence operation: " + method.getName());
                });
    return new JpaAssessmentAssignmentStore(
        null, null, null, Mappers.getMapper(AssessmentAssignmentMapper.class), em);
  }
}
