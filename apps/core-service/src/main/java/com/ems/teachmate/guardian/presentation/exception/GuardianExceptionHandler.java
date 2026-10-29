package com.ems.teachmate.guardian.presentation.exception;

import com.ems.teachmate.guardian.domain.exception.*;
import com.ems.teachmate.guardian.presentation.controller.GuardianLinkController;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.util.List;
import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice(assignableTypes = GuardianLinkController.class)
class GuardianExceptionHandler {
  @ExceptionHandler(GuardianInvalidRequestException.class)
  ResponseEntity<ProblemDetail> invalidRequest(
      GuardianInvalidRequestException e, HttpServletResponse response) {
    return problem(
        HttpStatus.BAD_REQUEST,
        "INVALID_REQUEST",
        "Yêu cầu không hợp lệ",
        e.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(GuardianIdempotencyConflictException.class)
  ResponseEntity<ProblemDetail> idempotency(
      GuardianIdempotencyConflictException e, HttpServletResponse response) {
    return problem(
        HttpStatus.CONFLICT,
        "IDEMPOTENCY_KEY_REUSED",
        "Yêu cầu bị trùng",
        e.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler({
    org.springframework.web.bind.MissingRequestHeaderException.class,
    org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class
  })
  ResponseEntity<ProblemDetail> malformed(Exception e, HttpServletResponse response) {
    return problem(
        HttpStatus.BAD_REQUEST,
        "INVALID_REQUEST",
        "Yêu cầu không hợp lệ",
        "Vui lòng kiểm tra định dạng dữ liệu và mã yêu cầu.",
        response,
        List.of());
  }

  @ExceptionHandler(GuardianInvitationNotFoundException.class)
  ResponseEntity<ProblemDetail> handleGuardianInvitationNotFound(
      GuardianInvitationNotFoundException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.valueOf(404),
        "GUARDIAN_INVITATION_NOT_FOUND",
        "Không tìm thấy lời mời liên kết.",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(GuardianInvitationExpiredException.class)
  ResponseEntity<ProblemDetail> handleGuardianInvitationExpired(
      GuardianInvitationExpiredException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.valueOf(410),
        "GUARDIAN_INVITATION_EXPIRED",
        "Liên kết đã hết hạn. Vui lòng đề nghị gửi lại lời mời.",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(GuardianInvitationUnavailableException.class)
  ResponseEntity<ProblemDetail> handleGuardianInvitationUnavailable(
      GuardianInvitationUnavailableException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.valueOf(409),
        "GUARDIAN_INVITATION_UNAVAILABLE",
        "Lời mời không còn khả dụng. Vui lòng đề nghị gửi lại lời mời.",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(GuardianInvitationEmailMismatchException.class)
  ResponseEntity<ProblemDetail> handleGuardianInvitationEmailMismatch(
      GuardianInvitationEmailMismatchException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.valueOf(403),
        "GUARDIAN_INVITATION_EMAIL_MISMATCH",
        "Vui lòng đăng nhập bằng email phụ huynh đã nhận lời mời.",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(GuardianLinkNotFoundException.class)
  ResponseEntity<ProblemDetail> handleGuardianLinkNotFound(
      GuardianLinkNotFoundException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.valueOf(404),
        "GUARDIAN_LINK_NOT_FOUND",
        "Không tìm thấy liên kết học sinh.",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(GuardianStudentNotFoundException.class)
  ResponseEntity<ProblemDetail> handleGuardianStudentNotFound(
      GuardianStudentNotFoundException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.valueOf(404),
        "GUARDIAN_STUDENT_NOT_FOUND",
        "Không tìm thấy học sinh đang học trong lớp.",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(GuardianLinkAlreadyActiveException.class)
  ResponseEntity<ProblemDetail> handleGuardianLinkAlreadyActive(
      GuardianLinkAlreadyActiveException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.valueOf(409),
        "GUARDIAN_LINK_ALREADY_ACTIVE",
        "Tài khoản phụ huynh đã được liên kết với học sinh.",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(GuardianLinkStateConflictException.class)
  ResponseEntity<ProblemDetail> handleGuardianLinkStateConflict(
      GuardianLinkStateConflictException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.valueOf(409),
        "GUARDIAN_LINK_STATE_CONFLICT",
        "Liên kết đã bị hủy.",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(GuardianActionNotAllowedException.class)
  ResponseEntity<ProblemDetail> handleGuardianActionNotAllowed(
      GuardianActionNotAllowedException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.valueOf(403),
        "GUARDIAN_ACTION_NOT_ALLOWED",
        "Bạn không có quyền thực hiện thao tác liên kết này.",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(GuardianMailUnavailableException.class)
  ResponseEntity<ProblemDetail> handleGuardianMailUnavailable(
      GuardianMailUnavailableException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.valueOf(503),
        "GUARDIAN_MAIL_UNAVAILABLE",
        "Chưa thể gửi email xác nhận. Vui lòng thử lại sau.",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
  ResponseEntity<ProblemDetail> unreadable(
      org.springframework.http.converter.HttpMessageNotReadableException exception,
      HttpServletResponse response) {
    return problem(
        HttpStatus.BAD_REQUEST,
        "INVALID_REQUEST",
        "Yêu cầu không hợp lệ",
        "Vui lòng kiểm tra định dạng dữ liệu và trạng thái thành viên.",
        response,
        List.of());
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ProblemDetail> validation(
      MethodArgumentNotValidException exception, HttpServletResponse response) {
    List<FieldViolation> errors =
        exception.getBindingResult().getFieldErrors().stream()
            .map(
                error ->
                    new FieldViolation(
                        "/" + error.getField().replace('.', '/'),
                        validationCode(error.getCode()),
                        "Giá trị không hợp lệ."))
            .toList();
    return problem(
        HttpStatus.UNPROCESSABLE_CONTENT,
        "VALIDATION_ERROR",
        "Dữ liệu không hợp lệ",
        "Vui lòng kiểm tra lại các trường thông tin.",
        response,
        errors);
  }

  private ResponseEntity<ProblemDetail> problem(
      HttpStatus status,
      String code,
      String title,
      String message,
      HttpServletResponse response,
      List<FieldViolation> errors) {
    ProblemDetail detail = ProblemDetail.forStatusAndDetail(status, message);
    detail.setType(URI.create("https://teachmate.example/problems/" + code.toLowerCase()));
    detail.setTitle(title);
    detail.setProperty("code", code);
    detail.setProperty("correlationId", response.getHeader("X-Correlation-ID"));
    if (!errors.isEmpty()) detail.setProperty("errors", errors);
    return ResponseEntity.status(status).body(detail);
  }

  private String validationCode(String annotation) {
    return switch (annotation == null ? "" : annotation) {
      case "NotBlank", "NotNull" -> "REQUIRED";
      case "Email", "Pattern" -> "INVALID_FORMAT";
      case "Size" -> "INVALID_LENGTH";
      default -> "INVALID_VALUE";
    };
  }

  record FieldViolation(String field, String code, String message) {}
}
