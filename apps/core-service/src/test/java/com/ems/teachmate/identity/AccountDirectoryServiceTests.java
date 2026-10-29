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
}
