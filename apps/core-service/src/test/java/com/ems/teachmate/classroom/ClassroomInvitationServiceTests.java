package com.ems.teachmate.classroom;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.classroom.application.port.out.ClassroomInvitationStore;
import com.ems.teachmate.classroom.application.port.out.EnrollmentLifecycleStore;
import com.ems.teachmate.classroom.application.port.out.EnrollmentStore;
import com.ems.teachmate.classroom.application.service.ClassroomInvitationService;
import com.ems.teachmate.classroom.application.service.EnrollmentCreatedEvents;
import com.ems.teachmate.classroom.domain.exception.ClassroomInvitationRejectedException;
import com.ems.teachmate.classroom.domain.model.ClassroomInvitation;
import com.ems.teachmate.classroom.domain.model.ClassroomStatus;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import com.ems.teachmate.classroom.domain.model.JoinTarget;
import com.ems.teachmate.identity.application.port.in.StudentAccessUseCase;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ClassroomInvitationServiceTests {
  private final ClassroomInvitationStore invitations = mock(ClassroomInvitationStore.class);
  private final EnrollmentLifecycleStore lifecycle = mock(EnrollmentLifecycleStore.class);
  private final EnrollmentStore enrollments = mock(EnrollmentStore.class);
  private final StudentAccessUseCase students = mock(StudentAccessUseCase.class);
  private final EnrollmentCreatedEvents events = mock(EnrollmentCreatedEvents.class);
  private final Instant created = Instant.parse("2026-10-29T00:00:00Z");
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test-invitation-expiry");
  private final UUID workspace = UUID.randomUUID();
  private final UUID classroom = UUID.randomUUID();
  private final UUID id = UUID.randomUUID();

  private ClassroomInvitation invitation() {
    return new ClassroomInvitation(
        id,
        workspace,
        classroom,
        tenant.accountId(),
        UUID.randomUUID(),
        created,
        created.plus(ClassroomInvitation.VALIDITY),
        null,
        false);
  }

  private ClassroomInvitationService service(Instant now, Instant closedAt) {
    when(students.canJoinClassroom(tenant)).thenReturn(true);
    when(invitations.forStudent(id, tenant.accountId())).thenReturn(Optional.of(invitation()));
    when(lifecycle.lockClass(any(), eq(classroom)))
        .thenReturn(
            new JoinTarget(
                classroom, workspace, "Lớp", "Toán", null, ClassroomStatus.ACTIVE, 1, closedAt));
    when(enrollments.find(workspace, classroom, tenant.accountId())).thenReturn(Optional.empty());
    when(enrollments.create(workspace, classroom, tenant.accountId()))
        .thenReturn(
            new Enrollment(
                UUID.randomUUID(),
                classroom,
                tenant.accountId(),
                EnrollmentStatus.ACTIVE,
                now,
                null));
    return new ClassroomInvitationService(
        invitations, lifecycle, enrollments, students, events, Clock.fixed(now, ZoneOffset.UTC));
  }

  @Test
  void expiresAtExact168HourBoundaryWithoutCreatingEnrollment() {
    Instant expiry = created.plusSeconds(168 * 3600);
    assertThat(invitation().pendingAt(expiry.minusNanos(1))).isTrue();
    assertThat(invitation().pendingAt(expiry)).isFalse();
    assertThatThrownBy(() -> service(expiry, null).accept(tenant, id))
        .isInstanceOfSatisfying(
            ClassroomInvitationRejectedException.class,
            e -> assertThat(e.code()).isEqualTo("CLASSROOM_INVITATION_EXPIRED"));
    verify(enrollments, never()).create(any(), any(), any());
    verifyNoInteractions(events);
  }

  @Test
  void permitsAcceptanceJustBeforeExpiryAndUsesStudentActor() {
    service(created.plusSeconds(168 * 3600).minusNanos(1), null).accept(tenant, id);
    verify(enrollments).create(workspace, classroom, tenant.accountId());
    verify(events).publish(eq(workspace), any(), eq(tenant.correlationId()));
  }

  @Test
  void closureDoesNotModifyOrExtendInvitation() {
    Instant now = created.plusSeconds(3600);
    assertThatThrownBy(() -> service(now, now).accept(tenant, id))
        .isInstanceOfSatisfying(
            ClassroomInvitationRejectedException.class,
            e -> assertThat(e.code()).isEqualTo("CLASSROOM_ADMISSION_CLOSED"));
    verify(invitations, never()).save(any());
    verify(enrollments, never()).create(any(), any(), any());
  }
}
