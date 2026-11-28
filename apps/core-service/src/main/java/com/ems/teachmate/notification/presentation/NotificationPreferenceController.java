package com.ems.teachmate.notification.presentation;

import com.ems.teachmate.notification.application.port.in.NotificationPreferences;
import com.ems.teachmate.notification.domain.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("${teachmate.api.prefix}/notifications/preferences")
@PreAuthorize("isAuthenticated()")
public class NotificationPreferenceController {
  private final NotificationPreferences preferences;

  @GetMapping
  List<NotificationPreference> get(@RequestAttribute("tenantContext") TenantContext tenant) {
    return preferences.get(tenant);
  }

  @PutMapping("/{type}")
  NotificationPreference set(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable NotificationType type,
      @Valid @RequestBody Change request) {
    return preferences.set(
        tenant, new NotificationPreference(type, request.inApp(), request.email()));
  }

  record Change(@NotNull Boolean inApp, @NotNull Boolean email) {}
}
