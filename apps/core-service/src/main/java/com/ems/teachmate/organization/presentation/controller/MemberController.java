package com.ems.teachmate.organization.presentation.controller;

import com.ems.teachmate.identity.domain.model.MembershipStatus;
import com.ems.teachmate.organization.application.command.ChangeMemberRoleCommand;
import com.ems.teachmate.organization.application.command.ChangeMemberStatusCommand;
import com.ems.teachmate.organization.application.port.in.MemberManagementUseCase;
import com.ems.teachmate.organization.application.query.MemberView;
import com.ems.teachmate.organization.application.query.MembershipChangeView;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${teachmate.api.prefix}")
@RequiredArgsConstructor
public class MemberController {
  private final MemberManagementUseCase members;

  @GetMapping("/organizations/current/members")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'MEMBERSHIP_READ')")
  List<MemberView> findAll(@RequestAttribute("tenantContext") TenantContext tenant) {
    return members.findAll(tenant);
  }

  @PutMapping("/organizations/current/members/{membershipId}/role")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'MEMBERSHIP_MANAGE')")
  MemberView changeRole(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID membershipId,
      @Valid @RequestBody ChangeMemberRoleRequest request) {
    return members.changeRole(
        new ChangeMemberRoleCommand(tenant, membershipId, request.role(), request.reason()));
  }

  @PutMapping("/organizations/current/members/{membershipId}/status")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'MEMBERSHIP_MANAGE')")
  MemberView changeStatus(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID membershipId,
      @Valid @RequestBody ChangeMemberStatusRequest request) {
    return members.changeStatus(
        new ChangeMemberStatusCommand(tenant, membershipId, request.status(), request.reason()));
  }

  @GetMapping("/organizations/current/members/{membershipId}/history")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'MEMBERSHIP_READ')")
  List<MembershipChangeView> history(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID membershipId) {
    return members.history(tenant, membershipId);
  }

  record ChangeMemberRoleRequest(
      @NotBlank @Pattern(regexp = "ORG_MANAGER|TEACHER|REVIEWER") String role,
      @NotBlank @Size(max = 500) String reason) {}

  record ChangeMemberStatusRequest(
      @NotNull MembershipStatus status, @NotBlank @Size(max = 500) String reason) {}
}
