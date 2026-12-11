package com.ems.teachmate.notification.application.service;

import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.notification.application.exception.NotificationInvalidException;
import com.ems.teachmate.notification.application.exception.NotificationRejectedException;
import com.ems.teachmate.notification.application.port.in.NotificationPreferences;
import com.ems.teachmate.notification.application.port.out.NotificationStore;
import com.ems.teachmate.notification.domain.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NotificationPreferenceService implements NotificationPreferences {
  private final NotificationStore store;
  private final AccountLookupUseCase accounts;
  private final Clock clock;

  @Transactional(readOnly = true)
  public List<NotificationPreference> get(TenantContext tenant) {
    authorize(tenant);
    return store.preferences(tenant.accountId());
  }

  @Transactional
  public NotificationPreference set(TenantContext tenant, NotificationPreference preference) {
    authorize(tenant);
    if (preference.type() == NotificationType.MODERATION) {
      throw new NotificationInvalidException("type", "Loại thông báo này không có tùy chọn kênh.");
    }
    store.setPreference(tenant.accountId(), preference, clock.instant());
    return preference;
  }

  private void authorize(TenantContext tenant) {
    if (!accounts.hasActiveMembership(tenant.accountId(), tenant.tenantId()))
      throw new NotificationRejectedException(true);
  }
}
