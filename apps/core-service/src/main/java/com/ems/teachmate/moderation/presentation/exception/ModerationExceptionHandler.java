package com.ems.teachmate.moderation.presentation.exception;

import com.ems.teachmate.identity.domain.exception.AdminSelfLockException;
import com.ems.teachmate.identity.domain.exception.AdminStateConflictException;
import com.ems.teachmate.identity.domain.exception.AdminTargetNotFoundException;
import com.ems.teachmate.identity.domain.exception.LastPlatformAdminException;
import com.ems.teachmate.identity.domain.exception.PlatformAdminAccessDeniedException;
import com.ems.teachmate.moderation.domain.exception.*;
import com.ems.teachmate.moderation.presentation.controller.AbuseReportController;
import com.ems.teachmate.moderation.presentation.controller.ModerationAdminController;
import com.ems.teachmate.moderation.presentation.controller.MyModerationController;
import com.ems.teachmate.observability.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Order(0)
@RestControllerAdvice(
    assignableTypes = {
      AbuseReportController.class,
      ModerationAdminController.class,
      MyModerationController.class
    })
public class ModerationExceptionHandler {
  private static final Logger LOG = LoggerFactory.getLogger(ModerationExceptionHandler.class);

  @ExceptionHandler({DataAccessException.class, TransactionException.class})
  ResponseEntity<ProblemDetail> storageFailure(
      RuntimeException error, HttpServletResponse response) {
    // PostgreSQL details may contain the full row, including evidence or internal reasons.
    LOG.error(
        "Moderation persistence failed; correlationId={}, errorType={}",
        response.getHeader(CorrelationIdFilter.HEADER),
        error.getClass().getSimpleName());
    return problem(
        500, "INTERNAL_ERROR", "Hệ thống đang gặp sự cố. Vui lòng thử lại sau.", response, null);
  }

  @ExceptionHandler({
    ModerationAccessDeniedException.class,
    PlatformAdminAccessDeniedException.class,
    AccessDeniedException.class
  })
  ResponseEntity<ProblemDetail> denied(HttpServletResponse response) {
    return problem(
        403,
        "MODERATION_ACCESS_DENIED",
        new ModerationAccessDeniedException().getMessage(),
        response,
        null);
  }

  @ExceptionHandler({ModerationTargetNotFoundException.class, AdminTargetNotFoundException.class})
  ResponseEntity<ProblemDetail> targetMissing(HttpServletResponse response) {
    return problem(
        404,
        "MODERATION_TARGET_NOT_FOUND",
        new ModerationTargetNotFoundException().getMessage(),
        response,
        null);
  }

  @ExceptionHandler(ModerationCaseNotFoundException.class)
  ResponseEntity<ProblemDetail> caseMissing(
      ModerationCaseNotFoundException error, HttpServletResponse response) {
    return problem(404, "MODERATION_CASE_NOT_FOUND", error.getMessage(), response, null);
  }

  @ExceptionHandler({
    ModerationStateConflictException.class,
    AdminStateConflictException.class,
    AdminSelfLockException.class,
    LastPlatformAdminException.class
  })
  ResponseEntity<ProblemDetail> conflict(RuntimeException error, HttpServletResponse response) {
    return problem(409, "MODERATION_STATE_CONFLICT", error.getMessage(), response, null);
  }

  @ExceptionHandler(ReportDuplicateException.class)
  ResponseEntity<ProblemDetail> duplicate(
      ReportDuplicateException error, HttpServletResponse response) {
    return problem(409, "MODERATION_REPORT_DUPLICATE", error.getMessage(), response, null);
  }

  @ExceptionHandler(AppealExistsException.class)
  ResponseEntity<ProblemDetail> appealExists(
      AppealExistsException error, HttpServletResponse response) {
    return problem(409, "MODERATION_APPEAL_EXISTS", error.getMessage(), response, null);
  }

  @ExceptionHandler(AppealNotAllowedException.class)
  ResponseEntity<ProblemDetail> appealDenied(
      AppealNotAllowedException error, HttpServletResponse response) {
    String code =
        error.windowClosed() ? "MODERATION_APPEAL_WINDOW_CLOSED" : "MODERATION_APPEAL_NOT_ALLOWED";
    return problem(422, code, error.getMessage(), response, "/decisionId");
  }

  @ExceptionHandler(SelfReportException.class)
  ResponseEntity<ProblemDetail> selfReport(
      SelfReportException error, HttpServletResponse response) {
    return problem(422, "MODERATION_SELF_REPORT", error.getMessage(), response, "/targetId");
  }

  @ExceptionHandler(InvalidModerationRequestException.class)
  ResponseEntity<ProblemDetail> validation(
      InvalidModerationRequestException error, HttpServletResponse response) {
    return problem(422, "VALIDATION_ERROR", error.getMessage(), response, error.field());
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ResponseEntity<ProblemDetail> invalidJson(HttpServletResponse response) {
    return problem(400, "INVALID_JSON", "Nội dung yêu cầu không hợp lệ.", response, null);
  }

  @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
  ResponseEntity<ProblemDetail> unsupportedMedia(HttpServletResponse response) {
    return problem(
        415, "UNSUPPORTED_MEDIA_TYPE", "Báo cáo chỉ hỗ trợ nội dung JSON.", response, null);
  }

  @ExceptionHandler(ReportRateLimitedException.class)
  ResponseEntity<ProblemDetail> rateLimit(
      ReportRateLimitedException error, HttpServletResponse response) {
    response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(error.retryAfterSeconds()));
    return problem(429, "MODERATION_REPORT_RATE_LIMITED", error.getMessage(), response, null);
  }

  private static ResponseEntity<ProblemDetail> problem(
      int status, String code, String message, HttpServletResponse response, String field) {
    ProblemDetail detail =
        ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(status), message);
    detail.setTitle("Không thể xử lý yêu cầu kiểm duyệt");
    detail.setType(
        URI.create("https://teachmate.example/problems/" + code.toLowerCase(Locale.ROOT)));
    detail.setProperty("code", code);
    detail.setProperty("correlationId", response.getHeader(CorrelationIdFilter.HEADER));
    if (field != null) {
      detail.setProperty("errors", List.of(new FieldViolation(field, code, message)));
    }
    return ResponseEntity.status(status)
        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
        .body(detail);
  }

  record FieldViolation(String field, String code, String message) {}
}
