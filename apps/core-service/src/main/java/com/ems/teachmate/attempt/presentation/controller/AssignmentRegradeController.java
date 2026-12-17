package com.ems.teachmate.attempt.presentation.controller;

import com.ems.teachmate.attempt.application.port.in.AssignmentRegrades;
import com.ems.teachmate.attempt.application.port.in.QuestionFeedbacks;
import com.ems.teachmate.attempt.presentation.controller.AttemptResponses.RegradePreview;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("${teachmate.api.prefix}/assessments/{assessmentId}/assignments/{assignmentId}")
public class AssignmentRegradeController {
  private static final String MANAGE =
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE')";
  private static final String READ =
      MANAGE
          + " or @tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_REVIEW')";
  private final QuestionFeedbacks feedback;
  private final AssignmentRegrades regrades;

  @GetMapping("/question-feedback")
  @PreAuthorize(READ)
  QuestionFeedbacks.Listing listAssignmentQuestionFeedback(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @PathVariable UUID assignmentId) {
    return feedback.listForAssignment(tenant, assessmentId, assignmentId);
  }

  @PostMapping("/question-feedback/{feedbackId}/dismissal")
  @PreAuthorize(MANAGE)
  QuestionFeedbacks.Feedback dismissAssignmentQuestionFeedback(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @PathVariable UUID assignmentId,
      @PathVariable UUID feedbackId,
      @Valid @RequestBody QuestionFeedbackRequest.Dismissal request) {
    return feedback.dismiss(tenant, assessmentId, assignmentId, feedbackId, request.noteText());
  }

  @PostMapping("/regrade-previews")
  @PreAuthorize(MANAGE)
  RegradePreview previewAssignmentRegrade(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @PathVariable UUID assignmentId,
      @Valid @RequestBody RegradeRequest.Preview request) {
    return RegradePreview.from(
        regrades.preview(
            tenant, assessmentId, assignmentId, request.questionId(), request.version()));
  }

  @PostMapping("/regrades")
  @PreAuthorize(MANAGE)
  ResponseEntity<AssignmentRegrades.Receipt> regradeAssignment(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @PathVariable UUID assignmentId,
      @Valid @RequestBody RegradeRequest request) {
    AssignmentRegrades.Action action =
        regrades.regrade(
            tenant,
            assessmentId,
            assignmentId,
            request.questionId(),
            request.version(),
            request.reasonText());
    return ResponseEntity.status(action.created() ? 201 : 200).body(action.receipt());
  }

  @GetMapping("/regrades")
  @PreAuthorize(READ)
  AssignmentRegrades.History listAssignmentRegrades(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @PathVariable UUID assignmentId) {
    return regrades.history(tenant, assessmentId, assignmentId);
  }
}
