package com.ems.teachmate.featureflag.presentation.exception;

import com.ems.teachmate.featureflag.application.exception.InvalidFlagChangeQueryException;
import com.ems.teachmate.featureflag.domain.exception.*;
import com.ems.teachmate.observability.CorrelationIdFilter;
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

@RestControllerAdvice(basePackages = "com.ems.teachmate.featureflag.presentation.controller")
@Order(0)
public class FeatureFlagExceptionHandler {
  @ExceptionHandler({
    FeatureFlagKeyTakenException.class,
    FeatureFlagConflictException.class,
    FeatureFlagNotFoundException.class,
    InvalidFlagKeyException.class,
    FlagTenantNotFoundException.class,
    InvalidFlagRuleException.class,
    InvalidFlagChangeQueryException.class
  })
  ResponseEntity<ProblemDetail> business(RuntimeException exception, HttpServletRequest request) {
    Error error =
        switch (exception) {
          case FeatureFlagKeyTakenException ignored ->
              new Error(409, "FEATURE_FLAG_KEY_TAKEN", null);
          case FeatureFlagConflictException ignored ->
              new Error(409, "FEATURE_FLAG_CONFLICT", null);
          case FeatureFlagNotFoundException ignored ->
              new Error(404, "FEATURE_FLAG_NOT_FOUND", null);
          case InvalidFlagKeyException ignored ->
              new Error(
                  422,
                  "FEATURE_FLAG_KEY_INVALID",
                  request.getRequestURI().endsWith("/feature-flags") ? "key" : "flagKey");
          case FlagTenantNotFoundException ignored ->
              new Error(422, "FEATURE_FLAG_TENANT_NOT_FOUND", "tenantId");
          case InvalidFlagChangeQueryException query ->
              new Error(422, "VALIDATION_ERROR", query.field());
          default -> new Error(422, "FEATURE_FLAG_RULE_INVALID", "state");
        };
    return result(error.status(), error.code(), exception.getMessage(), error.field(), request);
  }

  private ResponseEntity<ProblemDetail> result(
      int status, String code, String message, String field, HttpServletRequest request) {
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
