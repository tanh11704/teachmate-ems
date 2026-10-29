package com.ems.teachmate.classroom.presentation.controller;

import com.ems.teachmate.classroom.application.port.in.ClassroomInvitationUseCase;
import com.ems.teachmate.classroom.application.query.ClassroomInvitationPage;
import com.ems.teachmate.classroom.application.query.EnrollmentResponse;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("${teachmate.api.prefix}/classrooms")
public class ClassroomInvitationController {
  private final ClassroomInvitationUseCase invitations;

  @GetMapping("/my-invitations")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_JOIN')")
  ClassroomInvitationPage mine(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return invitations.list(tenant, page, size);
  }

  @PostMapping("/my-invitations/{invitationId}/accept")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_JOIN')")
  EnrollmentResponse accept(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID invitationId) {
    return EnrollmentResponse.from(invitations.accept(tenant, invitationId));
  }
}
