package com.ems.teachmate.classroom.presentation.controller;

import com.ems.teachmate.classroom.application.port.in.EnrollmentManagementUseCase;
import com.ems.teachmate.classroom.application.port.in.StudentEnrollmentUseCase;
import com.ems.teachmate.classroom.application.query.EnrollmentResponse;
import com.ems.teachmate.classroom.application.query.JoinSettingsView;
import com.ems.teachmate.classroom.application.query.StudentEnrollmentPage;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("${teachmate.api.prefix}/classrooms")
public class EnrollmentControlsController {
  private final EnrollmentManagementUseCase management;
  private final StudentEnrollmentUseCase students;

  @GetMapping("/{classroomId}/join-settings")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication,#tenant,'CLASSROOM_READ')")
  JoinSettingsView settings(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID classroomId) {
    return management.settings(tenant, classroomId);
  }

  @PutMapping("/{classroomId}/join-settings")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication,#tenant,'CLASSROOM_MANAGE')")
  JoinSettingsView configure(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID classroomId,
      @Valid @RequestBody PolicyRequest request) {
    return management.configure(
        tenant, classroomId, request.capacity(), request.joinCodeExpiresAt());
  }

  @PostMapping("/{classroomId}/join-code/rotate")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication,#tenant,'CLASSROOM_MANAGE')")
  JoinSettingsView rotate(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID classroomId) {
    return management.rotate(tenant, classroomId);
  }

  @PostMapping("/{classroomId}/enrollments/{enrollmentId}/remove")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication,#tenant,'CLASSROOM_MANAGE')")
  EnrollmentResponse remove(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID classroomId,
      @PathVariable UUID enrollmentId) {
    return EnrollmentResponse.from(management.remove(tenant, classroomId, enrollmentId));
  }

  @PostMapping("/{classroomId}/enrollments/{enrollmentId}/restore")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication,#tenant,'CLASSROOM_MANAGE')")
  EnrollmentResponse restore(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID classroomId,
      @PathVariable UUID enrollmentId) {
    return EnrollmentResponse.from(management.restore(tenant, classroomId, enrollmentId));
  }

  @GetMapping("/my-enrollments")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication,#tenant,'CLASSROOM_JOIN')")
  StudentEnrollmentPage mine(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return students.mine(tenant, page, size);
  }

  @PostMapping("/my-enrollments/{enrollmentId}/withdraw")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication,#tenant,'CLASSROOM_JOIN')")
  EnrollmentResponse withdraw(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID enrollmentId) {
    return EnrollmentResponse.from(students.withdraw(tenant, enrollmentId));
  }

  record PolicyRequest(@Min(1) Integer capacity, Instant joinCodeExpiresAt) {}
}
