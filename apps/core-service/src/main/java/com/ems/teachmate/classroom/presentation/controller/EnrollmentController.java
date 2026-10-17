package com.ems.teachmate.classroom.presentation.controller;

import com.ems.teachmate.classroom.application.port.in.ClassroomRosterUseCase;
import com.ems.teachmate.classroom.application.port.in.EnrollmentUseCase;
import com.ems.teachmate.classroom.application.query.EnrollmentView;
import com.ems.teachmate.classroom.application.query.JoinPreview;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("${teachmate.api.prefix}/classrooms")
public class EnrollmentController {
  private final EnrollmentUseCase enrollments;
  private final ClassroomRosterUseCase roster;

  @PostMapping("/join-preview")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'OWN_PROGRESS_READ')")
  JoinPreview preview(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @Valid @RequestBody PreviewRequest request) {
    return enrollments.preview(tenant, request.code());
  }

  @PostMapping("/join")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'OWN_PROGRESS_READ')")
  Enrollment join(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @Valid @RequestBody JoinRequest request) {
    return enrollments.join(tenant, request.code(), request.classroomId());
  }

  @GetMapping("/{classroomId}/enrollments")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_READ')")
  List<EnrollmentView> roster(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID classroomId) {
    return roster.roster(tenant, classroomId);
  }

  record PreviewRequest(@NotBlank @Pattern(regexp = "[A-Z2-9]{8}") String code) {}

  record JoinRequest(
      @NotBlank @Pattern(regexp = "[A-Z2-9]{8}") String code, @NotNull UUID classroomId) {}
}
