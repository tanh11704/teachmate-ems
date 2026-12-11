package com.ems.teachmate.notification;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.notification.application.exception.NotificationInvalidException;
import com.ems.teachmate.notification.application.exception.NotificationRejectedException;
import com.ems.teachmate.notification.application.port.out.NotificationStore;
import com.ems.teachmate.notification.application.service.NotificationPreferenceService;
import com.ems.teachmate.notification.domain.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class NotificationPreferenceTests {
  private final NotificationStore store = mock(NotificationStore.class);
  private final AccountLookupUseCase accounts = mock(AccountLookupUseCase.class);
  private final Instant now = Instant.parse("2026-11-28T00:00:00Z");
  private final NotificationPreferenceService service =
      new NotificationPreferenceService(store, accounts, Clock.fixed(now, ZoneOffset.UTC));
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test");

  @Test
  void preferencesBelongToActorAndSupportAllFourConfigurableTypes() {
    when(accounts.hasActiveMembership(tenant.accountId(), tenant.tenantId())).thenReturn(true);
    for (NotificationType type :
        EnumSet.of(
            NotificationType.ASSIGNMENT,
            NotificationType.RESULT,
            NotificationType.RISK,
            NotificationType.REPORT)) {
      NotificationPreference value = new NotificationPreference(type, false, true);
      assertThat(service.set(tenant, value)).isEqualTo(value);
      verify(store).setPreference(tenant.accountId(), value, now);
    }
    service.get(tenant);
    verify(store).preferences(tenant.accountId());
  }

  @Test
  void moderationNoticeIsNotAConfigurablePreference() {
    when(accounts.hasActiveMembership(tenant.accountId(), tenant.tenantId())).thenReturn(true);
    assertThatThrownBy(
            () ->
                service.set(
                    tenant, new NotificationPreference(NotificationType.MODERATION, false, false)))
        .isInstanceOfSatisfying(
            NotificationInvalidException.class,
            error -> assertThat(error.field()).isEqualTo("type"));
    verifyNoInteractions(store);
  }

  @Test
  void suspendedOrForeignMembershipCannotReadOrWriteAccountSettings() {
    assertThatThrownBy(() -> service.get(tenant)).isInstanceOf(NotificationRejectedException.class);
    assertThatThrownBy(
            () ->
                service.set(
                    tenant, new NotificationPreference(NotificationType.ASSIGNMENT, false, true)))
        .isInstanceOf(NotificationRejectedException.class);
    verifyNoInteractions(store);
  }
}
