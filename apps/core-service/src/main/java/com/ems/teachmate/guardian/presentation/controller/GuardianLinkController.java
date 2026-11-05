package com.ems.teachmate.guardian.presentation.controller;

import com.ems.teachmate.guardian.application.command.*;
import com.ems.teachmate.guardian.application.port.in.*;
import com.ems.teachmate.guardian.application.query.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("${teachmate.api.prefix}")
@RequiredArgsConstructor
public class GuardianLinkController {
  private final GuardianInvitationUseCase invitations;
  private final GuardianLinkUseCase links;

  @PostMapping("/guardian-links/student/invitations")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize(
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'GUARDIAN_LINK_REQUEST')")
  public IssuedGuardianInvitationView createStudentGuardianInvitation(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestHeader("Idempotency-Key") String idempotencyKey,
      @Valid @RequestBody CreateStudentGuardianInvitationRequest request) {
    return invitations.createForStudent(
        new CreateStudentGuardianInvitationCommand(tenant, request.parentEmail(), idempotencyKey));
  }

  @GetMapping("/guardian-links/student")
  @PreAuthorize(
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'GUARDIAN_LINK_REQUEST')")
  public StudentGuardianLinksView listStudentGuardianLinks(
      @RequestAttribute("tenantContext") TenantContext tenant) {
    return new StudentGuardianLinksView(
        invitations.listForStudent(tenant), links.linksForStudent(tenant));
  }

  @DeleteMapping("/guardian-links/student/invitations/{invitationId}")
  @PreAuthorize(
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'GUARDIAN_LINK_REQUEST')")
  public GuardianInvitationView revokeStudentGuardianInvitation(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID invitationId) {
    return invitations.revokePendingForStudent(tenant, invitationId);
  }

  @PostMapping("/guardian-links/school/invitations")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize(
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'GUARDIAN_LINK_SCHOOL_INVITE')")
  public IssuedGuardianInvitationView createSchoolGuardianInvitation(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestHeader("Idempotency-Key") String idempotencyKey,
      @Valid @RequestBody CreateSchoolGuardianInvitationRequest request) {
    return invitations.createForSchool(
        new CreateSchoolGuardianInvitationCommand(
            tenant,
            request.classroomId(),
            request.enrollmentId(),
            request.parentEmail(),
            idempotencyKey));
  }

  @GetMapping("/guardian-links/school/invitations")
  @PreAuthorize(
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'GUARDIAN_LINK_SCHOOL_INVITE')")
  public List<GuardianInvitationView> listSchoolGuardianInvitations(
      @RequestAttribute("tenantContext") TenantContext tenant) {
    return invitations.listForSchool(tenant);
  }

  @DeleteMapping("/guardian-links/school/invitations/{invitationId}")
  @PreAuthorize(
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'GUARDIAN_LINK_SCHOOL_INVITE')")
  public GuardianInvitationView revokeSchoolGuardianInvitation(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID invitationId) {
    return invitations.revokePendingForSchool(tenant, invitationId);
  }

  @PostMapping("/guardian-links/accept")
  @PreAuthorize(
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'CHILD_PROGRESS_READ')")
  public LinkedChildView acceptGuardianInvitation(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestHeader("Idempotency-Key") String idempotencyKey,
      @Valid @RequestBody AcceptGuardianInvitationRequest request) {
    return invitations.accept(
        new AcceptGuardianInvitationCommand(
            tenant, request.secret(), tenant.correlationId(), idempotencyKey));
  }

  @GetMapping("/guardian-links/children")
  @PreAuthorize(
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'CHILD_PROGRESS_READ')")
  public List<LinkedChildView> listLinkedChildren(
      @RequestAttribute("tenantContext") TenantContext tenant) {
    return links.listChildren(tenant);
  }

  @GetMapping("/guardian-links/children/{studentId}")
  @PreAuthorize(
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'CHILD_PROGRESS_READ')")
  public LinkedChildView getLinkedChild(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID studentId) {
    return links.getChild(tenant, studentId);
  }

  @GetMapping("/guardian-links/parent/history")
  @PreAuthorize(
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'CHILD_PROGRESS_READ')")
  public List<GuardianLinkHistoryView> listGuardianLinkHistory(
      @RequestAttribute("tenantContext") TenantContext tenant) {
    return links.historyForParent(tenant);
  }

  @PostMapping("/guardian-links/{linkId}/revoke")
  @PreAuthorize(
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'CHILD_PROGRESS_READ') or @tenantAuthorization.hasPermission(authentication, #tenant, 'GUARDIAN_LINK_REQUEST')")
  public GuardianLinkHistoryView revokeGuardianLink(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID linkId,
      @Valid @RequestBody RevokeGuardianLinkRequest request) {
    return links.revoke(new RevokeGuardianLinkCommand(tenant, linkId, request.reason()));
  }

  record CreateStudentGuardianInvitationRequest(
      @NotBlank @Email @Size(max = 254) String parentEmail) {}

  record CreateSchoolGuardianInvitationRequest(
      @NotNull UUID classroomId,
      @NotNull UUID enrollmentId,
      @NotBlank @Email @Size(max = 254) String parentEmail) {}

  record AcceptGuardianInvitationRequest(@NotBlank @Size(max = 128) String secret) {
    @Override
    public String toString() {
      return "AcceptGuardianInvitationRequest[secret=<redacted>]";
    }
  }

  record RevokeGuardianLinkRequest(@Size(max = 500) String reason) {}
}
