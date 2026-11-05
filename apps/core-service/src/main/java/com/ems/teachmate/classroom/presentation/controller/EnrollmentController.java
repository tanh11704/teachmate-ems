package com.ems.teachmate.classroom.presentation.controller;

import com.ems.teachmate.classroom.application.port.in.ClassroomRosterUseCase;
import com.ems.teachmate.classroom.application.port.in.EnrollmentUseCase;
import com.ems.teachmate.classroom.application.query.EnrollmentPageView;
import com.ems.teachmate.classroom.application.query.EnrollmentResponse;
import com.ems.teachmate.classroom.application.query.JoinPreview;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("${teachmate.api.prefix}/classrooms")
public class EnrollmentController {
  private final EnrollmentUseCase enrollments;
  private final ClassroomRosterUseCase roster;

  @PostMapping("/join-preview")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_JOIN')")
  JoinPreview preview(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @Valid @RequestBody PreviewRequest request) {
    return enrollments.preview(tenant, request.code());
  }

  @PostMapping("/join")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_JOIN')")
  EnrollmentResponse join(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @Valid @RequestBody JoinRequest request) {
    return EnrollmentResponse.from(enrollments.join(tenant, request.code(), request.classroomId()));
  }

  @GetMapping("/{classroomId}/enrollments")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_READ')")
  EnrollmentPageView roster(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID classroomId,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return roster.roster(tenant, classroomId, page, size);
  }

  record PreviewRequest(@NotBlank @Pattern(regexp = "[A-Z2-9]{8}") String code) {}

  record JoinRequest(
      @NotBlank @Pattern(regexp = "[A-Z2-9]{8}") String code, @NotNull UUID classroomId) {}
}
