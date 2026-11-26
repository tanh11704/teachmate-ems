package com.ems.teachmate.classroom.presentation.controller;

import com.ems.teachmate.classroom.application.port.in.ClassroomCollaboratorUseCase;
import com.ems.teachmate.classroom.application.query.ClassroomCollaboratorList;
import com.ems.teachmate.classroom.application.query.ClassroomCollaboratorView;
import com.ems.teachmate.classroom.application.query.CollaborationInvitationPage;
import com.ems.teachmate.classroom.domain.model.CollaboratorRole;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("${teachmate.api.prefix}/classrooms")
public class ClassroomCollaboratorController {
  private final ClassroomCollaboratorUseCase collaborators;

  @GetMapping("/{classroomId}/collaborators")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_READ')")
  ClassroomCollaboratorList list(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID classroomId) {
    return collaborators.list(tenant, classroomId);
  }

  @PostMapping("/{classroomId}/collaborators")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_MANAGE')")
  ClassroomCollaboratorView invite(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID classroomId,
      @Valid @RequestBody InviteRequest request) {
    return collaborators.invite(tenant, classroomId, request.email(), request.role());
  }

  @PostMapping("/{classroomId}/collaborators/{collaboratorId}/revoke")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_MANAGE')")
  ClassroomCollaboratorView revoke(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID classroomId,
      @PathVariable UUID collaboratorId) {
    return collaborators.revoke(tenant, classroomId, collaboratorId);
  }

  @GetMapping("/collaboration-invitations")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_READ')")
  CollaborationInvitationPage inbox(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return collaborators.inbox(tenant, page, size);
  }

  @PostMapping("/collaboration-invitations/{collaboratorId}/accept")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_READ')")
  ClassroomCollaboratorView accept(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID collaboratorId) {
    return collaborators.accept(tenant, collaboratorId);
  }

  @PostMapping("/collaboration-invitations/{collaboratorId}/decline")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_READ')")
  ClassroomCollaboratorView decline(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID collaboratorId) {
    return collaborators.decline(tenant, collaboratorId);
  }

  public record InviteRequest(
      @NotBlank @Email @Size(max = 254) String email, @NotNull CollaboratorRole role) {}
}
