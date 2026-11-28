package com.ems.teachmate.notification.application.port.in;

import com.ems.teachmate.notification.domain.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;

public interface NotificationPreferences {
  List<NotificationPreference> get(TenantContext tenant);

  NotificationPreference set(TenantContext tenant, NotificationPreference preference);
}
