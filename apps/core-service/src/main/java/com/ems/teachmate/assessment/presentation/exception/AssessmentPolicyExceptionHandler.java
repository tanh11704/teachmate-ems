package com.ems.teachmate.assessment.presentation.exception;

import com.ems.teachmate.assessment.domain.exception.AssessmentNotPublishableException;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.exception.AssignmentRecipientsException;
import com.ems.teachmate.assessment.presentation.controller.AssessmentAccommodationController;
import com.ems.teachmate.assessment.presentation.controller.AssessmentAssignmentController;
import com.ems.teachmate.assessment.presentation.controller.AssessmentBlueprintController;
import com.ems.teachmate.assessment.presentation.controller.AssessmentItemsController;
import com.ems.teachmate.assessment.presentation.controller.AssessmentPolicyController;
import com.ems.teachmate.assessment.presentation.controller.AssessmentPublicationController;
import com.ems.teachmate.assessment.presentation.controller.ItemAnalysisController;
import com.ems.teachmate.assessment.presentation.controller.StudentAssignmentController;
import com.ems.teachmate.attempt.presentation.controller.AssignmentRegradeController;
import com.ems.teachmate.attempt.presentation.controller.AssignmentResultController;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

@RestControllerAdvice(
    assignableTypes = {
      AssessmentPolicyController.class,
      AssessmentItemsController.class,
      AssessmentBlueprintController.class,
      AssessmentPublicationController.class,
      ItemAnalysisController.class,
      AssessmentAssignmentController.class,
      AssessmentAccommodationController.class,
      StudentAssignmentController.class,
      AssignmentRegradeController.class,
      AssignmentResultController.class
    })
class AssessmentPolicyExceptionHandler {
  @ExceptionHandler(AssessmentNotPublishableException.class)
  ResponseEntity<ProblemDetail> notPublishable(
      AssessmentNotPublishableException exception, HttpServletResponse response) {
    HttpStatus status =
        exception.error()
                == com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError
                    .ASSESSMENT_FEEDBACK_FROZEN
            ? HttpStatus.CONFLICT
            : HttpStatus.UNPROCESSABLE_CONTENT;
    ProblemDetail detail =
        problem(status, exception.code(), AssessmentPolicyMessages.of(exception), response);
    detail.setProperty(
        "errors",
        exception.blockers().stream()
            .map(
                b ->
                    violation(
                        b.field(),
                        AssessmentPolicyMessages.blocker(b.code()),
                        "ASSESSMENT_" + b.code().name()))
            .toList());
    return ResponseEntity.status(status).body(detail);
  }

  @ExceptionHandler(AssessmentPolicyException.class)
  ResponseEntity<ProblemDetail> policy(
      AssessmentPolicyException exception, HttpServletResponse response) {
    return policyProblem(exception, exception.field(), response);
  }

  @ExceptionHandler(InvalidAssessmentRequestException.class)
  ResponseEntity<ProblemDetail> invalidRequest(
      InvalidAssessmentRequestException exception, HttpServletResponse response) {
    return policyProblem(exception.violation(), exception.field(), response);
  }

  private ResponseEntity<ProblemDetail> policyProblem(
      AssessmentPolicyException exception, String field, HttpServletResponse response) {
    HttpStatus status =
        switch (exception.error()) {
          case ASSIGNMENT_CONCEPTS_NOT_ALLOWED, INVALID_ASSIGNMENT_ACCOMMODATION ->
              HttpStatus.UNPROCESSABLE_CONTENT;
          case ASSIGNMENT_TARGET_INVALID -> HttpStatus.UNPROCESSABLE_CONTENT;
          case ASSIGNMENT_CLASSROOM_NOT_FOUND -> HttpStatus.NOT_FOUND;
          case ASSIGNMENT_GROUP_LABEL_INVALID -> HttpStatus.UNPROCESSABLE_CONTENT;
          case ASSIGNMENT_NOT_FOUND -> HttpStatus.NOT_FOUND;
          case ASSIGNMENT_CONFLICT -> HttpStatus.CONFLICT;
          case ASSIGNMENT_DUPLICATE_RECIPIENT -> HttpStatus.CONFLICT;
          case ASSIGNMENT_CLASSROOM_ARCHIVED -> HttpStatus.CONFLICT;
          case ASSIGNMENT_PUBLICATION_NOT_FOUND -> HttpStatus.NOT_FOUND;
          case ASSIGNMENT_RECIPIENT_NOT_ELIGIBLE -> HttpStatus.UNPROCESSABLE_CONTENT;
          case ASSIGNMENT_WINDOW_INVALID -> HttpStatus.UNPROCESSABLE_CONTENT;
          case ASSIGNMENT_CONCEPTS_REQUIRED -> HttpStatus.UNPROCESSABLE_CONTENT;
          case ASSIGNMENT_DIAGNOSTIC_SCOPE_UNCOVERED -> HttpStatus.UNPROCESSABLE_CONTENT;
          case ASSIGNMENT_CONCEPT_NOT_FOUND -> HttpStatus.UNPROCESSABLE_CONTENT;
          case ASSIGNMENT_CLASSROOM_EMPTY -> HttpStatus.UNPROCESSABLE_CONTENT;

          case ASSESSMENT_ACCESS_DENIED -> HttpStatus.FORBIDDEN;
          case ASSESSMENT_NOT_FOUND -> HttpStatus.NOT_FOUND;
          case ASSESSMENT_NOT_PUBLISHABLE,
              INVALID_ASSESSMENT_BLUEPRINT,
              ASSESSMENT_BLUEPRINT_DUPLICATE_CELL,
              ASSESSMENT_BLUEPRINT_CONCEPT_INVALID,
              INVALID_ASSESSMENT_ITEMS,
              ASSESSMENT_ITEM_DUPLICATE,
              ASSESSMENT_ITEM_NOT_FOUND,
              ASSESSMENT_ITEM_NOT_READY,
              ASSESSMENT_ITEM_LICENSE_REQUIRED,
              ASSESSMENT_ITEM_VERSION_OUTDATED,
              STUDENT_ASSIGNMENT_FILTER_INVALID,
              INVALID_ASSESSMENT_POLICY ->
              HttpStatus.UNPROCESSABLE_CONTENT;
          case ASSESSMENT_PUBLICATION_CONFLICT,
              ASSESSMENT_FEEDBACK_FROZEN,
              ASSESSMENT_BLUEPRINT_VERSION_CONFLICT,
              BLUEPRINT_GENERATION_CONFLICT,
              ASSESSMENT_ITEMS_VERSION_CONFLICT,
              POLICY_VERSION_CONFLICT,
              ASSESSMENT_NOT_EDITABLE,
              ASSESSMENT_WINDOW_CLOSED,
              ATTEMPT_LIMIT_EXCEEDED,
              ATTEMPT_DEADLINE_PASSED,
              RECONNECT_EXPIRED,
              FEEDBACK_NOT_AVAILABLE ->
              HttpStatus.CONFLICT;
        };
    String message = AssessmentPolicyMessages.of(exception);
    ProblemDetail detail = problem(status, exception.code(), message, response);
    if (exception instanceof AssignmentRecipientsException recipients
        && !recipients.duplicateEnrollmentIds().isEmpty())
      detail.setProperty("duplicateEnrollmentIds", recipients.duplicateEnrollmentIds());
    List<String> fields = field == null ? exception.fields() : List.of(field);
    if (!fields.isEmpty())
      detail.setProperty(
          "errors",
          fields.stream()
              .map(
                  f ->
                      violation(
                          f,
                          message,
                          (exception.code().contains("ITEM")
                                  || exception.code().contains("BLUEPRINT")
                                  || exception.code().startsWith("ASSIGNMENT_"))
                              ? exception.code()
                              : "INVALID_VALUE"))
              .toList());
    return ResponseEntity.status(status).body(detail);
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ResponseEntity<ProblemDetail> malformed(HttpServletResponse response) {
    return ResponseEntity.badRequest()
        .body(
            problem(
                HttpStatus.BAD_REQUEST,
                "INVALID_REQUEST",
                "Dữ liệu hoặc thời gian không đúng định dạng.",
                response));
  }

  @ExceptionHandler(HandlerMethodValidationException.class)
  ResponseEntity<ProblemDetail> parameterValidation(
      HandlerMethodValidationException exception, HttpServletResponse response) {
    ProblemDetail detail =
        problem(
            HttpStatus.UNPROCESSABLE_CONTENT,
            "VALIDATION_ERROR",
            "Vui lòng kiểm tra tham số yêu cầu.",
            response);
    detail.setProperty(
        "errors",
        exception.getParameterValidationResults().stream()
            .map(
                result ->
                    violation(
                        Objects.requireNonNullElse(
                            result.getMethodParameter().getParameterName(), "parameter"),
                        "Giá trị không hợp lệ."))
            .toList());
    return ResponseEntity.unprocessableContent().body(detail);
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ProblemDetail> validation(
      MethodArgumentNotValidException exception, HttpServletResponse response) {
    ProblemDetail detail =
        problem(
            HttpStatus.UNPROCESSABLE_CONTENT,
            "VALIDATION_ERROR",
            "Vui lòng kiểm tra cấu hình bài đánh giá.",
            response);
    detail.setProperty(
        "errors",
        exception.getBindingResult().getFieldErrors().stream()
            .map(e -> violation(e.getField(), AssessmentPolicyMessages.invalidField(e.getField())))
            .toList());
    return ResponseEntity.unprocessableContent().body(detail);
  }

  private Map<String, String> violation(String field, String message) {
    return violation(field, message, "INVALID_VALUE");
  }

  private Map<String, String> violation(String field, String message, String code) {
    return Map.of(
        "field",
        "/" + field.replace("[", "/").replace("]", "").replace('.', '/'),
        "code",
        code,
        "message",
        message);
  }

  private ProblemDetail problem(
      HttpStatus status, String code, String message, HttpServletResponse response) {
    ProblemDetail detail = ProblemDetail.forStatusAndDetail(status, message);
    detail.setTitle("Không thể xử lý cấu hình bài đánh giá");
    detail.setType(
        URI.create("https://teachmate.example/problems/" + code.toLowerCase(Locale.ROOT)));
    detail.setProperty("code", code);
    detail.setProperty("correlationId", response.getHeader("X-Correlation-ID"));
    return detail;
  }
}
