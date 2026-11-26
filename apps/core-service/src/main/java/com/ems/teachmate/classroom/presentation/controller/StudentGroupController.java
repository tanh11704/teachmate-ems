package com.ems.teachmate.classroom.presentation.controller;

import com.ems.teachmate.classroom.application.port.in.StudentGroupUseCase;
import com.ems.teachmate.classroom.application.query.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("${teachmate.api.prefix}/classrooms")
public class StudentGroupController {
  private final StudentGroupUseCase groups;

  @GetMapping("/{classroomId}/groups")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication,#tenant,'CLASSROOM_READ')")
  List<StudentGroupSummaryView> list(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID classroomId) {
    return groups.list(tenant, classroomId);
  }

  @PostMapping("/{classroomId}/groups")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication,#tenant,'CLASSROOM_MANAGE')")
  @ResponseStatus(HttpStatus.CREATED)
  StudentGroupView create(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID classroomId,
      @Valid @RequestBody NameRequest request) {
    return groups.create(tenant, classroomId, request.name());
  }

  @GetMapping("/{classroomId}/groups/{groupId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication,#tenant,'CLASSROOM_READ')")
  StudentGroupView detail(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID classroomId,
      @PathVariable UUID groupId) {
    return groups.detail(tenant, classroomId, groupId);
  }

  @PatchMapping("/{classroomId}/groups/{groupId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication,#tenant,'CLASSROOM_MANAGE')")
  StudentGroupView rename(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID classroomId,
      @PathVariable UUID groupId,
      @Valid @RequestBody NameRequest request) {
    return groups.rename(tenant, classroomId, groupId, request.name());
  }

  @PostMapping("/{classroomId}/groups/{groupId}/members")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication,#tenant,'CLASSROOM_MANAGE')")
  StudentGroupView addMembers(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID classroomId,
      @PathVariable UUID groupId,
      @Valid @RequestBody MembersRequest request) {
    return groups.addMembers(tenant, classroomId, groupId, request.enrollmentIds());
  }

  @DeleteMapping("/{classroomId}/groups/{groupId}/members/{enrollmentId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication,#tenant,'CLASSROOM_MANAGE')")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void removeMember(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID classroomId,
      @PathVariable UUID groupId,
      @PathVariable UUID enrollmentId) {
    groups.removeMember(tenant, classroomId, groupId, enrollmentId);
  }

  // Domain validation runs after NFC normalization and counts Unicode code points.
  record NameRequest(String name) {}

  record MembersRequest(@NotEmpty @Size(max = 100) List<@NotNull UUID> enrollmentIds) {}
}
