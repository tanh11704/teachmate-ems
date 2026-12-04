package com.ems.teachmate.organization.presentation.controller;

import com.ems.teachmate.observability.CorrelationIdFilter;
import com.ems.teachmate.organization.application.command.CreateInvitationCommand;
import com.ems.teachmate.organization.application.port.in.InvitationUseCase;
import com.ems.teachmate.organization.application.query.InvitationView;
import com.ems.teachmate.organization.application.query.IssuedInvitationView;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${teachmate.api.prefix}")
@RequiredArgsConstructor
public class InvitationController {
  private final InvitationUseCase invitations;

  @PostMapping("/organizations/current/invitations")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'MEMBERSHIP_MANAGE')")
  IssuedInvitationView create(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @Valid @RequestBody CreateInvitationRequest request) {
    return invitations.create(new CreateInvitationCommand(tenant, request.email(), request.role()));
  }

  @GetMapping("/organizations/current/invitations")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'MEMBERSHIP_READ')")
  List<InvitationView> findAll(@RequestAttribute("tenantContext") TenantContext tenant) {
    return invitations.findAll(tenant);
  }

  @DeleteMapping("/organizations/current/invitations/{invitationId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'MEMBERSHIP_MANAGE')")
  InvitationView revoke(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID invitationId) {
    return invitations.revoke(tenant, invitationId);
  }

  @PostMapping("/invitations/accept")
  InvitationView accept(
      JwtAuthenticationToken authentication,
      HttpServletRequest servletRequest,
      @Valid @RequestBody AcceptInvitationRequest request) {
    return invitations.accept(
        UUID.fromString(authentication.getName()),
        request.secret(),
        (String) servletRequest.getAttribute(CorrelationIdFilter.ATTRIBUTE));
  }

  record CreateInvitationRequest(
      @NotBlank @Email @Size(max = 254) String email,
      @NotBlank @Pattern(regexp = "ORG_MANAGER|TEACHER|REVIEWER") String role) {}

  record AcceptInvitationRequest(@NotBlank @Size(max = 128) String secret) {}
}
