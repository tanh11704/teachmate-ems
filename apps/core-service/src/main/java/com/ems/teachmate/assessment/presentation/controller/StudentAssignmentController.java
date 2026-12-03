package com.ems.teachmate.assessment.presentation.controller;

import com.ems.teachmate.assessment.application.port.in.StudentAssignments;
import com.ems.teachmate.assessment.application.port.out.StudentAssignmentCatalog.Bucket;
import com.ems.teachmate.assessment.application.query.StudentAssignmentPage;
import com.ems.teachmate.assessment.application.query.StudentAssignmentView;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.presentation.exception.StudentAssignmentAccessDeniedHandler;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authorization.method.HandleAuthorizationDenied;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("${teachmate.api.prefix}/student-assignments")
@PreAuthorize(
    "@tenantAuthorization.isAccount(authentication, #tenant) and"
        + " @studentMembershipAccess.isActiveStudent(#tenant)")
@HandleAuthorizationDenied(handlerClass = StudentAssignmentAccessDeniedHandler.class)
public class StudentAssignmentController {
  private final StudentAssignments assignments;

  @GetMapping
  StudentAssignmentPage list(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestParam(defaultValue = "OPEN") String status,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    Bucket bucket;
    try {
      bucket = Bucket.valueOf(status);
    } catch (IllegalArgumentException exception) {
      throw new AssessmentPolicyException(
          AssessmentPolicyError.STUDENT_ASSIGNMENT_FILTER_INVALID, "status");
    }
    return assignments.list(tenant, bucket, page, size);
  }

  @GetMapping("/{assignmentId}")
  StudentAssignmentView get(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID assignmentId) {
    return assignments.get(tenant, assignmentId);
  }
}
