package com.ems.teachmate.notification.application.port.in;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.*;

public interface Notifications {
  record Item(
      UUID id,
      String title,
      String body,
      Instant createdAt,
      Instant readAt,
      String emailStatus,
      int emailAttempts) {}

  record Inbox(List<Item> items, int page, int size, boolean hasNext) {}

  record EmailPreference(boolean emailOptIn) {}

  Inbox inbox(TenantContext tenant, int page, int size);

  Item detail(TenantContext tenant, UUID id);

  Item markRead(TenantContext tenant, UUID id);

  EmailPreference preference(TenantContext tenant);

  EmailPreference preference(TenantContext tenant, boolean enabled);
}
