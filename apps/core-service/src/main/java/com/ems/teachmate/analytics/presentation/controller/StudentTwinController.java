package com.ems.teachmate.analytics.presentation.controller;

import com.ems.teachmate.analytics.application.port.in.StudentTwinQuery;
import com.ems.teachmate.analytics.presentation.controller.StudentTwinResponses.StudentTwin;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("${teachmate.api.prefix}/classrooms/{classroomId}/enrollments/{enrollmentId}")
public class StudentTwinController {
  private final StudentTwinQuery query;

  @GetMapping("/student-twin")
  @PreAuthorize(
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'LEARNER_ANALYTICS_READ')")
  ResponseEntity<StudentTwin> getStudentTwin(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID classroomId,
      @PathVariable UUID enrollmentId) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(StudentTwin.from(query.get(tenant, classroomId, enrollmentId)));
  }
}
