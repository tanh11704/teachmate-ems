package com.ems.teachmate.identity.presentation.controller;

import com.ems.teachmate.identity.application.command.*;
import com.ems.teachmate.identity.application.port.in.PlatformAdministrationUseCase;
import com.ems.teachmate.identity.application.query.*;
import com.ems.teachmate.identity.domain.model.*;
import com.ems.teachmate.observability.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("${teachmate.api.prefix}/admin")
@PreAuthorize(
    "hasAuthority('PERMISSION_SYSTEM_MANAGE') and @platformAdminAuthorization.isPlatformAdmin(authentication)")
@RequiredArgsConstructor
public class PlatformAdminController {
  private final PlatformAdministrationUseCase admin;
  private final PlatformAdminActionCursorCodec cursors;

  @GetMapping("/accounts")
  List<AdminAccountSummary> searchAccounts(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) String q,
      @RequestParam(required = false) AccountStatus status,
      @RequestParam(defaultValue = "20") int limit) {
    return admin.searchAccounts(actor(jwt), q, status, limit);
  }

  @GetMapping("/tenants")
  List<AdminTenantSummary> searchTenants(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) String q,
      @RequestParam(required = false) WorkspaceType type,
      @RequestParam(required = false) WorkspaceStatus status,
      @RequestParam(defaultValue = "20") int limit) {
    return admin.searchTenants(actor(jwt), q, type, status, limit);
  }

  @GetMapping("/accounts/{accountId}/scope")
  AccountScopeView accountScope(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID accountId) {
    return admin.accountScope(actor(jwt), accountId);
  }

  @GetMapping("/tenants/{workspaceId}/scope")
  TenantScopeView tenantScope(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID workspaceId) {
    return admin.tenantScope(actor(jwt), workspaceId);
  }

  @PostMapping("/accounts/{accountId}/lock")
  PlatformAdminActionView lockAccount(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID accountId,
      @Valid @RequestBody AdminLockRequest body,
      HttpServletRequest request) {
    return admin.changeAccountLock(
        new ChangeAccountLockCommand(
            actor(jwt), accountId, true, body.reason(), correlation(request)));
  }

  @PostMapping("/accounts/{accountId}/unlock")
  PlatformAdminActionView unlockAccount(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID accountId,
      @Valid @RequestBody AdminLockRequest body,
      HttpServletRequest request) {
    return admin.changeAccountLock(
        new ChangeAccountLockCommand(
            actor(jwt), accountId, false, body.reason(), correlation(request)));
  }

  @PostMapping("/tenants/{workspaceId}/lock")
  PlatformAdminActionView lockTenant(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID workspaceId,
      @Valid @RequestBody AdminLockRequest body,
      HttpServletRequest request) {
    return admin.changeTenantLock(
        new ChangeTenantLockCommand(
            actor(jwt), workspaceId, true, body.reason(), correlation(request)));
  }

  @PostMapping("/tenants/{workspaceId}/unlock")
  PlatformAdminActionView unlockTenant(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID workspaceId,
      @Valid @RequestBody AdminLockRequest body,
      HttpServletRequest request) {
    return admin.changeTenantLock(
        new ChangeTenantLockCommand(
            actor(jwt), workspaceId, false, body.reason(), correlation(request)));
  }

  @GetMapping("/actions")
  ActionListResponse listActions(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) UUID accountId,
      @RequestParam(required = false) UUID workspaceId,
      @RequestParam(defaultValue = "20") int limit,
      @RequestParam(required = false) String cursor) {
    PlatformAdminActionPage page =
        admin.listActions(actor(jwt), accountId, workspaceId, limit, cursors.decode(cursor));
    return new ActionListResponse(
        page.items(), cursors.encode(page.nextCursor()), page.nextCursor() != null);
  }

  private UUID actor(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }

  private String correlation(HttpServletRequest request) {
    return (String) request.getAttribute(CorrelationIdFilter.ATTRIBUTE);
  }

  record AdminLockRequest(@NotBlank @Size(max = 500) String reason) {
    public AdminLockRequest {
      if (reason != null) reason = reason.trim();
    }
  }

  record ActionListResponse(
      List<PlatformAdminActionView> items, String nextCursor, boolean hasMore) {}
}
