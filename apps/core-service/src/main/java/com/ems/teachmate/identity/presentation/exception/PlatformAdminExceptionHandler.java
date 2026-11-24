package com.ems.teachmate.identity.presentation.exception;

import com.ems.teachmate.identity.domain.exception.*;
import com.ems.teachmate.identity.presentation.controller.PlatformAdminController;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.util.List;
import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice(assignableTypes = PlatformAdminController.class)
public class PlatformAdminExceptionHandler {
  @ExceptionHandler({
    PlatformAdminAccessDeniedException.class,
    LastPlatformAdminException.class,
    AdminSelfLockException.class,
    AdminTargetNotFoundException.class,
    AdminStateConflictException.class,
    TenantLockNotAllowedException.class,
    InvalidPlatformAdminRequestException.class
  })
  ResponseEntity<ProblemDetail> business(RuntimeException exception, HttpServletResponse response) {
    int status;
    String code;
    if (exception instanceof PlatformAdminAccessDeniedException) {
      status = 403;
      code = "PLATFORM_ADMIN_REQUIRED";
    } else if (exception instanceof LastPlatformAdminException) {
      status = 409;
      code = "LAST_PLATFORM_ADMIN";
    } else if (exception instanceof AdminSelfLockException) {
      status = 409;
      code = "ADMIN_SELF_LOCK_FORBIDDEN";
    } else if (exception instanceof AdminTargetNotFoundException) {
      status = 404;
      code = "ADMIN_TARGET_NOT_FOUND";
    } else if (exception instanceof AdminStateConflictException) {
      status = 409;
      code = "ADMIN_STATE_CONFLICT";
    } else if (exception instanceof TenantLockNotAllowedException) {
      status = 422;
      code = "TENANT_LOCK_NOT_ALLOWED";
    } else {
      status = 422;
      code = "VALIDATION_ERROR";
    }
    ResponseEntity<ProblemDetail> result = problem(status, code, exception.getMessage(), response);
    if (status == 422)
      result
          .getBody()
          .setProperty(
              "errors",
              List.of(
                  new FieldViolation(
                      exception instanceof InvalidPlatformAdminRequestException invalid
                          ? invalid.field()
                          : "/workspaceId",
                      code,
                      exception.getMessage())));
    return result;
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ProblemDetail> validation(
      MethodArgumentNotValidException exception, HttpServletResponse response) {
    ResponseEntity<ProblemDetail> result =
        problem(422, "VALIDATION_ERROR", "Vui lòng kiểm tra lại lý do thao tác.", response);
    result
        .getBody()
        .setProperty(
            "errors",
            exception.getBindingResult().getFieldErrors().stream()
                .map(
                    e ->
                        new FieldViolation(
                            "/" + e.getField(),
                            "NotBlank".equals(e.getCode()) ? "REQUIRED" : "INVALID_LENGTH",
                            "Lý do không được để trống và tối đa 500 ký tự."))
                .toList());
    return result;
  }

  @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
  ResponseEntity<ProblemDetail> invalidJson(HttpServletResponse response) {
    return problem(400, "INVALID_JSON", "Nội dung yêu cầu không hợp lệ.", response);
  }

  private ResponseEntity<ProblemDetail> problem(
      int status, String code, String message, HttpServletResponse response) {
    ProblemDetail detail =
        ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(status), message);
    detail.setTitle("Không thể thực hiện thao tác quản trị");
    detail.setType(
        URI.create(
            "https://teachmate.example/problems/" + code.toLowerCase(java.util.Locale.ROOT)));
    detail.setProperty("code", code);
    detail.setProperty("correlationId", response.getHeader("X-Correlation-ID"));
    return ResponseEntity.status(status).body(detail);
  }

  record FieldViolation(String field, String code, String message) {}
}
