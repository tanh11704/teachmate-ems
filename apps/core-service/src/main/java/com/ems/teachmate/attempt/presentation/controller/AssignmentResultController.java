package com.ems.teachmate.attempt.presentation.controller;

import com.ems.teachmate.attempt.application.port.in.AssignmentResults;
import com.ems.teachmate.attempt.presentation.controller.AttemptResponses.AssignmentAttemptResult;
import com.ems.teachmate.attempt.presentation.controller.AttemptResponses.AssignmentResultList;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("${teachmate.api.prefix}/assessments/{assessmentId}/assignments/{assignmentId}")
public class AssignmentResultController {
  private static final String READ =
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE') or @tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_REVIEW')";
  private final AssignmentResults results;

  @GetMapping("/results")
  @PreAuthorize(READ)
  AssignmentResultList listAssignmentResults(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @PathVariable UUID assignmentId) {
    return AssignmentResultList.from(results.list(tenant, assessmentId, assignmentId));
  }

  @GetMapping("/results/{attemptId}")
  @PreAuthorize(READ)
  AssignmentAttemptResult getAssignmentAttemptResult(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @PathVariable UUID assignmentId,
      @PathVariable UUID attemptId) {
    return AssignmentAttemptResult.from(
        results.detail(tenant, assessmentId, assignmentId, attemptId));
  }

  @PostMapping("/feedback-release")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE')")
  ResponseEntity<AssignmentResults.FeedbackRelease> releaseAssignmentFeedback(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @PathVariable UUID assignmentId) {
    AssignmentResults.ReleaseAction action = results.release(tenant, assessmentId, assignmentId);
    return ResponseEntity.status(action.created() ? 201 : 200).body(action.release());
  }
}
