package com.ems.teachmate.subscription.presentation.exception;

import com.ems.teachmate.observability.CorrelationIdFilter;
import com.ems.teachmate.subscription.application.exception.InvalidPlanChangeQueryException;
import com.ems.teachmate.subscription.domain.exception.*;
import com.ems.teachmate.subscription.domain.model.QuotaCode;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import org.springframework.core.annotation.Order;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(basePackages = "com.ems.teachmate.subscription.presentation.controller")
@Order(0)
public class SubscriptionExceptionHandler {
  @ExceptionHandler({
    PlanCodeTakenException.class,
    PlanVersionConflictException.class,
    InvalidPlanTermsException.class,
    InvalidPlanCodeException.class,
    InvalidEffectiveDateException.class,
    PlanAudienceMismatchException.class,
    PlanNotFoundException.class,
    SubscriptionNotApplicableException.class,
    SubscriptionAccessDeniedException.class,
    InvalidPlanChangeQueryException.class
  })
  ResponseEntity<ProblemDetail> business(RuntimeException exception, HttpServletRequest request) {
    Error error =
        switch (exception) {
          case SubscriptionAccessDeniedException ignored -> new Error(403, "ACCESS_DENIED", null);
          case PlanCodeTakenException ignored -> new Error(409, "PLAN_CODE_TAKEN", null);
          case PlanVersionConflictException ignored ->
              new Error(409, "PLAN_VERSION_CONFLICT", null);
          case InvalidPlanCodeException ignored ->
              new Error(
                  422,
                  "PLAN_CODE_INVALID",
                  request.getRequestURI().endsWith("/plans") ? "code" : "planCode");
          case InvalidEffectiveDateException ignored ->
              new Error(422, "PLAN_EFFECTIVE_DATE_INVALID", "effectiveFrom");
          case PlanAudienceMismatchException ignored ->
              new Error(422, "PLAN_AUDIENCE_MISMATCH", "planCode");
          case PlanNotFoundException ignored -> new Error(404, "PLAN_NOT_FOUND", null);
          case SubscriptionNotApplicableException ignored ->
              new Error(422, "SUBSCRIPTION_NOT_APPLICABLE", "subscriberKind");
          case InvalidPlanChangeQueryException query ->
              new Error(422, "VALIDATION_ERROR", query.field());
          default -> new Error(422, "PLAN_TERMS_INVALID", "terms");
        };
    return result(error.status(), error.code(), exception.getMessage(), error.field(), request);
  }

  private ResponseEntity<ProblemDetail> result(
      int status, String code, String message, String field, HttpServletRequest request) {
    for (QuotaCode quota : QuotaCode.values())
      message = message.replace(quota.name(), quota.displayName());
    return problem(
        status,
        code,
        message,
        request,
        field == null ? List.of() : List.of(new FieldViolation("/" + field, code, message)));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ProblemDetail> validation(
      MethodArgumentNotValidException exception, HttpServletRequest request) {
    return problem(
        422,
        "VALIDATION_ERROR",
        "Vui lòng kiểm tra lại các trường thông tin.",
        request,
        exception.getBindingResult().getFieldErrors().stream()
            .map(
                e ->
                    new FieldViolation(
                        "/"
                            + e.getField()
                                .replaceAll("\\[(\\d+)\\]", "/$1")
                                .replace("[]", "")
                                .replace('.', '/'),
                        "INVALID_VALUE",
                        "Giá trị không hợp lệ."))
            .toList());
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ResponseEntity<ProblemDetail> unreadable(HttpServletRequest request) {
    return result(400, "INVALID_REQUEST", "Dữ liệu yêu cầu không đúng định dạng.", null, request);
  }

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  ResponseEntity<ProblemDetail> parameter(
      MethodArgumentTypeMismatchException exception, HttpServletRequest request) {
    return result(
        422, "VALIDATION_ERROR", "Giá trị tham số không hợp lệ.", exception.getName(), request);
  }

  private ResponseEntity<ProblemDetail> problem(
      int status,
      String code,
      String message,
      HttpServletRequest request,
      List<FieldViolation> errors) {
    ProblemDetail detail =
        ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(status), message);
    detail.setType(
        URI.create("https://teachmate.example/problems/" + code.toLowerCase(Locale.ROOT)));
    detail.setTitle("Yêu cầu không hợp lệ");
    detail.setProperty("code", code);
    detail.setProperty("correlationId", request.getAttribute(CorrelationIdFilter.ATTRIBUTE));
    if (!errors.isEmpty()) detail.setProperty("errors", errors);
    return ResponseEntity.status(status).body(detail);
  }

  record FieldViolation(String field, String code, String message) {}

  private record Error(int status, String code, String field) {}
}
