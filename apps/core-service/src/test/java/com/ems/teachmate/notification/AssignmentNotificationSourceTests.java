package com.ems.teachmate.notification;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.assessment.application.port.out.*;
import com.ems.teachmate.assessment.application.service.*;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.AssessmentAssignment;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class AssignmentNotificationSourceTests {
  private final AssessmentAssignmentStore store = mock(AssessmentAssignmentStore.class);
  private final WorkspacePermissions permissions = mock(WorkspacePermissions.class);
  private final AssignmentNotificationSourceService source =
      new AssignmentNotificationSourceService(store, new AssessmentAuthorization(permissions));
  private final TenantContext producer =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test");
  private final UUID assessment = UUID.randomUUID(), assignment = UUID.randomUUID();

  @Test
  void neverResolvesRecipientsWithoutCurrentProducerPermissions() {
    assertThatThrownBy(() -> source.load(producer, assessment, assignment))
        .isInstanceOf(AssessmentPolicyException.class);
    verifyNoInteractions(store);
  }

  @Test
  void usesImmutableSnapshotNotCurrentGroupAndRejectsDifferentActorOrAssessment() {
    when(permissions.has(producer, "ASSESSMENT_MANAGE")).thenReturn(true);
    when(permissions.has(producer, "CLASSROOM_READ")).thenReturn(true);
    AssessmentAssignment row = mock(AssessmentAssignment.class);
    when(row.id()).thenReturn(assignment);
    when(row.assessmentId()).thenReturn(assessment);
    when(row.assignedBy()).thenReturn(producer.accountId());
    when(row.assignedAt()).thenReturn(Instant.EPOCH);
    UUID student = UUID.randomUUID();
    when(row.recipients())
        .thenReturn(List.of(new AssessmentAssignment.Recipient(UUID.randomUUID(), student)));
    when(store.find(producer, assignment)).thenReturn(Optional.of(row));
    assertThat(source.load(producer, assessment, assignment).studentIds()).containsExactly(student);
    assertThatThrownBy(() -> source.load(producer, UUID.randomUUID(), assignment))
        .isInstanceOf(AssessmentPolicyException.class);
    when(row.assignedBy()).thenReturn(UUID.randomUUID());
    assertThatThrownBy(() -> source.load(producer, assessment, assignment))
        .isInstanceOf(AssessmentPolicyException.class);
  }
}
