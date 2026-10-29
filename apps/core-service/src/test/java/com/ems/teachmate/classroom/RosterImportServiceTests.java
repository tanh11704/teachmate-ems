package com.ems.teachmate.classroom;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.classroom.application.port.in.ClassroomAccess;
import com.ems.teachmate.classroom.application.port.out.ClassroomInvitationStore;
import com.ems.teachmate.classroom.application.port.out.EnrollmentLifecycleStore;
import com.ems.teachmate.classroom.application.port.out.EnrollmentStore;
import com.ems.teachmate.classroom.application.query.RosterImportPreview;
import com.ems.teachmate.classroom.application.service.RosterImportService;
import com.ems.teachmate.classroom.domain.model.ClassroomStatus;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import com.ems.teachmate.classroom.domain.model.JoinTarget;
import com.ems.teachmate.identity.application.port.in.AccountDirectoryUseCase;
import com.ems.teachmate.identity.application.port.in.AccountDirectoryUseCase.StudentCandidate;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RosterImportServiceTests {
  @Test
  void reportsDuplicatesAndNeverReactivatesRemovedOrWithdrawnStudents() {
    ClassroomAccess access = mock(ClassroomAccess.class);
    EnrollmentLifecycleStore lifecycle = mock(EnrollmentLifecycleStore.class);
    EnrollmentStore enrollments = mock(EnrollmentStore.class);
    ClassroomInvitationStore invitations = mock(ClassroomInvitationStore.class);
    AccountDirectoryUseCase accounts = mock(AccountDirectoryUseCase.class);
    Instant now = Instant.parse("2026-10-29T00:00:00Z");
    TenantContext tenant =
        new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test-import-rules");
    UUID classId = UUID.randomUUID();
    UUID removed = UUID.randomUUID();
    UUID withdrawn = UUID.randomUUID();
    UUID active = UUID.randomUUID();
    UUID suspended = UUID.randomUUID();
    when(lifecycle.findClass(tenant, classId))
        .thenReturn(
            new JoinTarget(
                classId, tenant.tenantId(), "Lớp", "Toán", null, ClassroomStatus.ACTIVE, 1, null));
    when(accounts.studentsByEmails(eq(tenant), any()))
        .thenReturn(
            Map.of(
                "removed@example.test",
                    new StudentCandidate(removed, "An", "re***@example.test", null, true, false),
                "withdrawn@example.test",
                    new StudentCandidate(
                        withdrawn, "Bình", "wi***@example.test", null, true, false),
                "active@example.test",
                    new StudentCandidate(active, "Cường", "ac***@example.test", null, true, false),
                "suspended@example.test",
                    new StudentCandidate(
                        suspended, "Dung", "su***@example.test", null, true, true)));
    when(enrollments.findByStudents(eq(tenant.tenantId()), eq(classId), any()))
        .thenReturn(
            Map.of(
                removed,
                new Enrollment(
                    UUID.randomUUID(), classId, removed, EnrollmentStatus.REMOVED, now, null),
                withdrawn,
                new Enrollment(
                    UUID.randomUUID(), classId, withdrawn, EnrollmentStatus.WITHDRAWN, now, null),
                active,
                new Enrollment(
                    UUID.randomUUID(), classId, active, EnrollmentStatus.ACTIVE, now, null)));
    when(invitations.pending(any(), any(), any())).thenReturn(Map.of());
    RosterImportService service =
        new RosterImportService(
            access,
            lifecycle,
            enrollments,
            invitations,
            accounts,
            Clock.fixed(now, ZoneOffset.UTC),
            500);
    RosterImportPreview preview =
        service.preview(
            tenant,
            classId,
            "test.csv",
            "email\nremoved@example.test\nwithdrawn@example.test\nactive@example.test\nACTIVE@example.test\nsuspended@example.test",
            null);
    assertThat(preview.rows())
        .extracting(RosterImportPreview.Row::reasonCode)
        .containsExactly(
            "ENROLLMENT_REMOVED",
            "ALREADY_WITHDRAWN",
            "ALREADY_ACTIVE",
            "DUPLICATE_IN_FILE",
            "STUDENT_SUSPENDED");
    verify(access).requireManageable(tenant, classId);
    verify(enrollments, never()).create(any(), any(), any());
    verify(invitations, never()).save(any());
  }
}
