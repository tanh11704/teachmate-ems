package com.ems.teachmate.audit.presentation.exception;

import com.ems.teachmate.audit.application.exception.AuditExportTooLargeException;
import com.ems.teachmate.audit.application.exception.InvalidAuditQueryException;
import com.ems.teachmate.audit.presentation.controller.AuditTrailController;
import com.ems.teachmate.identity.domain.exception.PlatformAdminAccessDeniedException;
import com.ems.teachmate.observability.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = AuditTrailController.class)
public class AuditTrailExceptionHandler {
  @ExceptionHandler(InvalidAuditQueryException.class)
  ResponseEntity<ProblemDetail> validation(
      InvalidAuditQueryException exception, HttpServletResponse response) {
    String code = "VALIDATION_ERROR";
    ProblemDetail detail = problem(422, code, exception.getMessage(), response);
    detail.setProperty(
        "errors",
        List.of(new FieldViolation("/" + exception.field(), code, exception.getMessage())));
    return ResponseEntity.status(422).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(detail);
  }

  @ExceptionHandler(PlatformAdminAccessDeniedException.class)
  ResponseEntity<ProblemDetail> denied(
      PlatformAdminAccessDeniedException exception, HttpServletResponse response) {
    return ResponseEntity.status(403)
        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
        .body(problem(403, "PLATFORM_ADMIN_REQUIRED", exception.getMessage(), response));
  }

  @ExceptionHandler(AuditExportTooLargeException.class)
  ResponseEntity<ProblemDetail> exportTooLarge(
      AuditExportTooLargeException exception, HttpServletResponse response) {
    return ResponseEntity.status(422)
        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
        .body(problem(422, "AUDIT_EXPORT_TOO_LARGE", exception.getMessage(), response));
  }

  private ProblemDetail problem(
      int status, String code, String message, HttpServletResponse response) {
    ProblemDetail detail =
        ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(status), message);
    detail.setTitle("Không thể truy vết audit");
    detail.setType(
        URI.create("https://teachmate.example/problems/" + code.toLowerCase(Locale.ROOT)));
    detail.setProperty("code", code);
    detail.setProperty("correlationId", response.getHeader(CorrelationIdFilter.HEADER));
    return detail;
  }

  record FieldViolation(String field, String code, String message) {}
}
