package com.ems.teachmate.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.ems.teachmate.identity.application.port.in.AccountDirectoryUseCase.StudentIdentity;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.application.service.AccountDirectoryService;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.AccountStatus;
import com.ems.teachmate.identity.domain.model.Membership;
import com.ems.teachmate.identity.domain.model.MembershipStatus;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AccountDirectoryServiceTests {
  @Test
  void missingReadPermissionDoesNotLoadAccountIdentities() {
    AccountStore accounts = mock(AccountStore.class);
    MembershipStore memberships = mock(MembershipStore.class);
    RbacStore permissions = mock(RbacStore.class);
    TenantContext tenant =
        new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test-roster-privacy");
    AccountDirectoryService directory =
        new AccountDirectoryService(accounts, permissions, memberships);
    assertThat(directory.studentsByIds(tenant, List.of(UUID.randomUUID()))).isEmpty();
    verifyNoInteractions(accounts);
  }

  @Test
  void staffLookupRequiresCurrentCallerMembershipAndReadAndAlwaysMasksEmail() {
    AccountStore accounts = mock(AccountStore.class);
    MembershipStore memberships = mock(MembershipStore.class);
    RbacStore permissions = mock(RbacStore.class);
    TenantContext tenant =
        new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "staff-directory-test");
    AccountDirectoryService directory =
        new AccountDirectoryService(accounts, permissions, memberships);
    UUID target = UUID.randomUUID();
    Instant now = Instant.now();
    assertThat(directory.teacherByEmail(tenant, "teacher@example.test")).isEmpty();
    assertThat(directory.staffByIds(tenant, List.of(target))).isEmpty();
    verifyNoInteractions(accounts);
    when(permissions.hasEffectivePermission(
            tenant.accountId(), tenant.tenantId(), "CLASSROOM_READ"))
        .thenReturn(true);
    assertThat(directory.staffByIds(tenant, List.of(target))).isEmpty();
    when(memberships.findActiveByAccountId(tenant.accountId()))
        .thenReturn(
            List.of(
                new Membership(
                    UUID.randomUUID(),
                    tenant.accountId(),
                    tenant.tenantId(),
                    "TEACHER",
                    MembershipStatus.ACTIVE,
                    now)));
    Account account =
        new Account(
            target,
            "teacher@example.test",
            null,
            null,
            null,
            null,
            AccountStatus.ACTIVE,
            null,
            now,
            now);
    when(accounts.findAllByEmailIn(List.of("teacher@example.test"))).thenReturn(List.of(account));
    when(accounts.findAllById(List.of(target))).thenReturn(List.of(account));
    assertThat(directory.teacherByEmail(tenant, "teacher@example.test").orElseThrow().eligible())
        .isFalse();
    when(memberships.hasActiveRole(target, tenant.tenantId(), "TEACHER")).thenReturn(true);
    when(permissions.hasEffectivePermission(target, tenant.tenantId(), "CLASSROOM_READ"))
        .thenReturn(true);
    assertThat(directory.teacherByEmail(tenant, "teacher@example.test").orElseThrow().eligible())
        .isTrue();
    assertThat(directory.staffByIds(tenant, List.of(target)).get(target).maskedEmail())
        .isEqualTo("te***@example.test");
    when(accounts.findAllByEmailIn(List.of("teacher@example.test")))
        .thenReturn(
            List.of(
                new Account(
                    target,
                    "teacher@example.test",
                    null,
                    null,
                    null,
                    null,
                    AccountStatus.SUSPENDED,
                    null,
                    now,
                    now)));
    assertThat(directory.teacherByEmail(tenant, "teacher@example.test").orElseThrow().eligible())
        .isFalse();
    when(memberships.findActiveByAccountId(tenant.accountId())).thenReturn(List.of());
    assertThat(directory.teacherByEmail(tenant, "teacher@example.test")).isEmpty();
    assertThat(directory.staffByIds(tenant, List.of(target))).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({
    "nguyen@example.test,ng***@example.test",
    "ab@example.test,a***@example.test",
    "a@example.test,***@example.test",
    "𐐀ab@example.test,𐐀a***@example.test"
  })
  void rosterReadersReceiveMaskedEmailWithoutTheFullEmailAndCanBeGrantedFullEmail(
      String email, String masked) {
    AccountStore accounts = mock(AccountStore.class);
    MembershipStore memberships = mock(MembershipStore.class);
    RbacStore permissions = mock(RbacStore.class);
    TenantContext tenant =
        new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test-masked-email");
    UUID studentId = UUID.randomUUID();
    Instant now = Instant.parse("2026-10-18T00:00:00Z");
    when(permissions.hasEffectivePermission(
            tenant.accountId(), tenant.tenantId(), "CLASSROOM_READ"))
        .thenReturn(true);
    when(memberships.findActiveByAccountId(tenant.accountId()))
        .thenReturn(
            List.of(
                new Membership(
                    UUID.randomUUID(),
                    tenant.accountId(),
                    tenant.tenantId(),
                    "TEACHER",
                    MembershipStatus.ACTIVE,
                    now)));
    when(accounts.findAllById(List.of(studentId)))
        .thenReturn(
            List.of(
                new Account(
                    studentId,
                    email,
                    null,
                    null,
                    null,
                    null,
                    AccountStatus.ACTIVE,
                    null,
                    now,
                    now)));
    AccountDirectoryService directory =
        new AccountDirectoryService(accounts, permissions, memberships);
    StudentIdentity identity = directory.studentsByIds(tenant, List.of(studentId)).get(studentId);
    assertThat(identity.maskedEmail()).isEqualTo(masked).isNotEqualTo(email);
    assertThat(identity.email()).isNull();
    when(permissions.hasEffectivePermission(
            tenant.accountId(), tenant.tenantId(), "CLASSROOM_ROSTER_EMAIL_READ"))
        .thenReturn(true);
    assertThat(directory.studentsByIds(tenant, List.of(studentId)).get(studentId).email())
        .isEqualTo(email);
    when(memberships.findActiveByAccountId(tenant.accountId())).thenReturn(List.of());
    assertThat(directory.studentsByIds(tenant, List.of(studentId))).isEmpty();
  }

  @Test
  void resolvesEmailCandidatesInBatchesAndRechecksMembershipAndEmailPermission() {
    AccountStore accounts = mock(AccountStore.class);
    MembershipStore memberships = mock(MembershipStore.class);
    RbacStore permissions = mock(RbacStore.class);
    AccountDirectoryService directory =
        new AccountDirectoryService(accounts, permissions, memberships);
    TenantContext tenant =
        new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test-email-directory");
    String email = "student@example.test";
    UUID student = UUID.randomUUID();
    Instant now = Instant.parse("2026-10-29T00:00:00Z");
    assertThat(directory.studentsByEmails(tenant, List.of(email))).isEmpty();
    verifyNoInteractions(accounts);
    when(permissions.hasEffectivePermission(
            tenant.accountId(), tenant.tenantId(), "CLASSROOM_READ"))
        .thenReturn(true);
    when(memberships.findActiveByAccountId(tenant.accountId()))
        .thenReturn(
            List.of(
                new Membership(
                    UUID.randomUUID(),
                    tenant.accountId(),
                    tenant.tenantId(),
                    "TEACHER",
                    MembershipStatus.ACTIVE,
                    now)));
    when(accounts.findAllByEmailIn(List.of(email)))
        .thenReturn(
            List.of(
                new Account(
                    student, email, "An", null, null, null, AccountStatus.ACTIVE, now, now, now)));
    when(memberships.eligibleClassroomStudents(List.of(student)))
        .thenReturn(java.util.Set.of(student));
    when(memberships.suspendedAccounts(tenant.tenantId(), List.of(student)))
        .thenReturn(java.util.Set.of());
    com.ems.teachmate.identity.application.port.in.AccountDirectoryUseCase.StudentCandidate
        candidate = directory.studentsByEmails(tenant, List.of(email)).get(email);
    assertThat(candidate.email()).isNull();
    assertThat(candidate.maskedEmail()).isEqualTo("st***@example.test");
    assertThat(candidate.eligible()).isTrue();
    verify(accounts).findAllByEmailIn(List.of(email));
    verify(accounts, never()).findById(any());
    when(permissions.hasEffectivePermission(
            tenant.accountId(), tenant.tenantId(), "CLASSROOM_ROSTER_EMAIL_READ"))
        .thenReturn(true);
    assertThat(directory.studentsByEmails(tenant, List.of(email)).get(email).email())
        .isEqualTo(email);
    when(memberships.findActiveByAccountId(tenant.accountId())).thenReturn(List.of());
    assertThat(directory.studentsByEmails(tenant, List.of(email))).isEmpty();
  }

  @Test
  void staffGrantSynchronizationReusesTheWorkspaceMembershipLock() {
    AccountStore accounts = mock(AccountStore.class);
    MembershipStore memberships = mock(MembershipStore.class);
    RbacStore permissions = mock(RbacStore.class);
    TenantContext tenant =
        new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "staff-lock-test");
    new AccountDirectoryService(accounts, permissions, memberships)
        .lockClassroomMemberships(tenant);
    verify(memberships).lockSeats(tenant.tenantId(), 3000);
    verifyNoMoreInteractions(memberships);
    verifyNoInteractions(accounts, permissions);
  }
}
