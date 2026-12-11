package com.ems.teachmate.classroom.presentation.controller;

import com.ems.teachmate.classroom.application.command.CreateClassroomCommand;
import com.ems.teachmate.classroom.application.command.UpdateClassroomCommand;
import com.ems.teachmate.classroom.application.port.in.ClassroomAccess;
import com.ems.teachmate.classroom.application.port.in.ClassroomUseCase;
import com.ems.teachmate.classroom.application.query.ClassroomView;
import com.ems.teachmate.platform.presentation.ApiResponse;
import com.ems.teachmate.platform.presentation.IdempotentCreate;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${teachmate.api.prefix}/classrooms")
@RequiredArgsConstructor
public class ClassroomController {
  private final IdempotentCreate idempotency;
  private final ClassroomAccess access;
  private final ClassroomUseCase classrooms;

  @GetMapping
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_READ')")
  List<ClassroomView> findByWorkspace(@RequestAttribute("tenantContext") TenantContext tenant) {
    return classrooms.findAll(tenant);
  }

  @GetMapping("/{classroomId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_READ')")
  ClassroomView get(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID classroomId) {
    return classrooms.get(tenant, classroomId);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_MANAGE')")
  ApiResponse<?> create(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestHeader("Idempotency-Key") String key,
      @Valid @RequestBody CreateRequest request) {
    access.requireCreateAccess(tenant);
    return idempotency.execute(
        tenant,
        "classroom.create",
        key,
        request,
        "CLASSROOM_MANAGE",
        () ->
            classrooms.create(
                new CreateClassroomCommand(
                    tenant,
                    request.name(),
                    request.subject(),
                    request.gradeLevel(),
                    request.academicYear())));
  }

  @Deprecated(forRemoval = true)
  @PostMapping("/{classroomId}")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_MANAGE')")
  ApiResponse<?> createLegacy(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID classroomId,
      @RequestHeader("Idempotency-Key") String key,
      @Valid @RequestBody CreateRequest request) {
    return create(tenant, key, request);
  }

  @PatchMapping("/{classroomId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_MANAGE')")
  ClassroomView update(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID classroomId,
      @Valid @RequestBody UpdateRequest request) {
    return classrooms.update(
        new UpdateClassroomCommand(
            tenant,
            classroomId,
            request.name(),
            request.subject(),
            request.gradeLevel(),
            request.academicYear()));
  }

  @PostMapping("/{classroomId}/archive")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_MANAGE')")
  ClassroomView archive(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID classroomId) {
    return classrooms.archive(tenant, classroomId);
  }

  @PostMapping("/{classroomId}/clone")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_MANAGE')")
  ApiResponse<?> clone(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID classroomId,
      @RequestHeader("Idempotency-Key") String key,
      @Valid @RequestBody CloneRequest request) {
    access.requireManageable(tenant, classroomId);
    return idempotency.execute(
        tenant,
        "classroom.clone:" + classroomId,
        key,
        request,
        "CLASSROOM_MANAGE",
        () -> classrooms.clone(tenant, classroomId, request.name()));
  }

  record CreateRequest(
      @NotBlank @Size(max = 160) String name,
      @NotBlank @Size(max = 120) String subject,
      @Size(max = 80) String gradeLevel,
      @Size(max = 9) @Pattern(regexp = "[0-9]{4}-[0-9]{4}") String academicYear) {}

  record UpdateRequest(
      @NotBlank @Size(max = 160) String name,
      @NotBlank @Size(max = 120) String subject,
      @Size(max = 80) String gradeLevel,
      @Size(max = 9) @Pattern(regexp = "[0-9]{4}-[0-9]{4}") String academicYear) {}

  record CloneRequest(@Size(max = 160) String name) {}
}
