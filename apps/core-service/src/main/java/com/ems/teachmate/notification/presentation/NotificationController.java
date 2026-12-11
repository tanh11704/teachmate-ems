package com.ems.teachmate.notification.presentation;

import com.ems.teachmate.notification.application.port.in.Notifications;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("${teachmate.api.prefix}/notifications")
@PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'OWN_PROGRESS_READ')")
public class NotificationController {
  private final Notifications notifications;

  @GetMapping
  Notifications.Inbox inbox(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return notifications.inbox(tenant, page, size);
  }

  @GetMapping("/{id}")
  Notifications.Item detail(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID id) {
    return notifications.detail(tenant, id);
  }

  @PutMapping("/{id}/read")
  Notifications.Item read(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID id) {
    return notifications.markRead(tenant, id);
  }

  @GetMapping("/email-preference")
  Notifications.EmailPreference preference(
      @RequestAttribute("tenantContext") TenantContext tenant) {
    return notifications.preference(tenant);
  }

  @PutMapping("/email-preference")
  Notifications.EmailPreference preference(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @Valid @RequestBody Preference request) {
    return notifications.preference(tenant, request.emailOptIn());
  }

  record Preference(@NotNull Boolean emailOptIn) {}
}
