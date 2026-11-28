package com.ems.teachmate.notification;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.identity.application.port.out.*;
import com.ems.teachmate.identity.application.service.NotificationContactService;
import com.ems.teachmate.identity.domain.model.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class NotificationContactTests {
  @Test
  void onlyActiveLearnerWithVerifiedMailboxAndCurrentPermissionCanReceiveEmail() {
    AccountStore accounts = mock(AccountStore.class);
    MembershipStore memberships = mock(MembershipStore.class);
    RbacStore permissions = mock(RbacStore.class);
    NotificationContactService lookup =
        new NotificationContactService(accounts, memberships, permissions);
    UUID student = UUID.randomUUID(), workspace = UUID.randomUUID();
    when(memberships.findActiveByAccountId(student))
        .thenReturn(
            List.of(
                new Membership(
                    UUID.randomUUID(),
                    student,
                    workspace,
                    "STUDENT",
                    MembershipStatus.ACTIVE,
                    Instant.EPOCH)));
    when(permissions.hasEffectivePermission(student, workspace, "OWN_PROGRESS_READ"))
        .thenReturn(true);
    when(accounts.findById(student))
        .thenReturn(
            Optional.of(
                new Account(
                    student,
                    "test@example.invalid",
                    "Test",
                    null,
                    null,
                    null,
                    AccountStatus.ACTIVE,
                    null,
                    Instant.EPOCH,
                    Instant.EPOCH)));
    assertThat(lookup.verifiedEmail(student)).isEmpty();
    when(accounts.findById(student))
        .thenReturn(
            Optional.of(
                new Account(
                    student,
                    "test@example.invalid",
                    "Test",
                    null,
                    null,
                    null,
                    AccountStatus.ACTIVE,
                    Instant.EPOCH,
                    Instant.EPOCH,
                    Instant.EPOCH)));
    assertThat(lookup.verifiedEmail(student)).contains("test@example.invalid");
    when(permissions.hasEffectivePermission(student, workspace, "OWN_PROGRESS_READ"))
        .thenReturn(false);
    assertThat(lookup.verifiedEmail(student)).isEmpty();
  }
}
