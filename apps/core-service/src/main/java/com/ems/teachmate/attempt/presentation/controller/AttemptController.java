package com.ems.teachmate.attempt.presentation.controller;

import com.ems.teachmate.attempt.application.port.in.AttemptAnswers;
import com.ems.teachmate.attempt.application.port.in.AttemptQueries;
import com.ems.teachmate.attempt.application.port.in.AttemptReviews;
import com.ems.teachmate.attempt.application.port.in.StartAttempt;
import com.ems.teachmate.attempt.presentation.controller.AttemptResponses.StudentAttempt;
import com.ems.teachmate.attempt.presentation.controller.AttemptResponses.StudentAttemptAnswer;
import com.ems.teachmate.attempt.presentation.controller.AttemptResponses.StudentAttemptReview;
import com.ems.teachmate.attempt.presentation.exception.AttemptAccessDeniedHandler;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authorization.method.HandleAuthorizationDenied;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("${teachmate.api.prefix}/attempts")
@PreAuthorize(
    "@tenantAuthorization.isAccount(authentication, #tenant) and @attemptTakerAccess.canTake(#tenant)")
@HandleAuthorizationDenied(handlerClass = AttemptAccessDeniedHandler.class)
public class AttemptController {
  private final StartAttempt start;
  private final AttemptQueries queries;
  private final AttemptAnswers answers;
  private final AttemptReviews reviews;

  @PostMapping
  ResponseEntity<StudentAttempt> start(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @Valid @RequestBody StartAttemptRequest request) {
    StartAttempt.Result result = start.start(tenant, request.assignmentId());
    return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
        .body(StudentAttempt.from(result.view()));
  }

  @GetMapping("/{attemptId}")
  StudentAttempt get(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID attemptId) {
    return StudentAttempt.from(queries.get(tenant, attemptId));
  }

  @PutMapping("/{attemptId}/answers/{questionId}")
  StudentAttemptAnswer saveAnswer(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID attemptId,
      @PathVariable UUID questionId,
      @RequestBody SaveAnswerRequest request) {
    return StudentAttemptAnswer.from(
        answers.save(tenant, attemptId, questionId, request.command()));
  }

  @DeleteMapping("/{attemptId}/answers/{questionId}")
  StudentAttemptAnswer clearAnswer(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID attemptId,
      @PathVariable UUID questionId,
      @RequestParam(value = "expectedVersion", required = false) String expectedVersion) {
    return StudentAttemptAnswer.from(
        answers.clear(
            tenant, attemptId, questionId, SaveAnswerRequest.parseVersion(expectedVersion)));
  }

  @PutMapping("/{attemptId}/reviews/current")
  StudentAttemptReview setReviewOpen(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID attemptId,
      @RequestBody ToggleAttemptReviewRequest request) {
    return StudentAttemptReview.from(reviews.setOpen(tenant, attemptId, request.value()));
  }

  @PutMapping("/{attemptId}/question-flags/{questionId}")
  StudentAttemptReview setQuestionFlag(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID attemptId,
      @PathVariable UUID questionId,
      @RequestBody ToggleAttemptReviewRequest request) {
    return StudentAttemptReview.from(
        reviews.setFlag(tenant, attemptId, questionId, request.value()));
  }
}
