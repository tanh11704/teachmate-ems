package com.ems.teachmate.organization.presentation.exception;

import com.ems.teachmate.organization.domain.exception.InvitationEmailMismatchException;
import com.ems.teachmate.organization.domain.exception.InvitationExpiredException;
import com.ems.teachmate.organization.domain.exception.InvitationNotFoundException;
import com.ems.teachmate.organization.domain.exception.InvitationRoleNotAllowedException;
import com.ems.teachmate.organization.domain.exception.InvitationUnavailableException;
import com.ems.teachmate.organization.domain.exception.LastOwnerRequiredException;
import com.ems.teachmate.organization.domain.exception.MemberAlreadyExistsException;
import com.ems.teachmate.organization.domain.exception.MemberChangeNotAllowedException;
import com.ems.teachmate.organization.domain.exception.MemberNotFoundException;
import com.ems.teachmate.organization.domain.exception.MemberStateConflictException;
import com.ems.teachmate.organization.domain.exception.OrganizationNotFoundException;
import com.ems.teachmate.organization.domain.exception.OrganizationSlugUnavailableException;
import com.ems.teachmate.organization.presentation.controller.InvitationController;
import com.ems.teachmate.organization.presentation.controller.MemberController;
import com.ems.teachmate.organization.presentation.controller.OrganizationController;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(
    assignableTypes = {
      OrganizationController.class,
      InvitationController.class,
      MemberController.class
    })
class OrganizationExceptionHandler {
  @ExceptionHandler(OrganizationNotFoundException.class)
  ResponseEntity<ProblemDetail> notFound(
      OrganizationNotFoundException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.NOT_FOUND,
        "ORGANIZATION_NOT_FOUND",
        "Không tìm thấy tổ chức",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(OrganizationSlugUnavailableException.class)
  ResponseEntity<ProblemDetail> slugUnavailable(
      OrganizationSlugUnavailableException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.CONFLICT,
        "ORGANIZATION_SLUG_UNAVAILABLE",
        "Định danh tổ chức không khả dụng",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(InvitationNotFoundException.class)
  ResponseEntity<ProblemDetail> invitationNotFound(
      InvitationNotFoundException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.NOT_FOUND,
        "INVITATION_NOT_FOUND",
        "Không tìm thấy lời mời",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(InvitationExpiredException.class)
  ResponseEntity<ProblemDetail> invitationExpired(
      InvitationExpiredException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.GONE,
        "INVITATION_EXPIRED",
        "Lời mời đã hết hạn",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(InvitationUnavailableException.class)
  ResponseEntity<ProblemDetail> invitationUnavailable(
      InvitationUnavailableException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.CONFLICT,
        "INVITATION_UNAVAILABLE",
        "Lời mời không còn khả dụng",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(InvitationEmailMismatchException.class)
  ResponseEntity<ProblemDetail> invitationEmailMismatch(
      InvitationEmailMismatchException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.FORBIDDEN,
        "INVITATION_EMAIL_MISMATCH",
        "Email không khớp",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(InvitationRoleNotAllowedException.class)
  ResponseEntity<ProblemDetail> invitationRoleNotAllowed(
      InvitationRoleNotAllowedException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.FORBIDDEN,
        "INVITATION_ROLE_NOT_ALLOWED",
        "Vai trò không được phép",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(MemberAlreadyExistsException.class)
  ResponseEntity<ProblemDetail> memberAlreadyExists(
      MemberAlreadyExistsException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.CONFLICT,
        "MEMBER_ALREADY_EXISTS",
        "Thành viên đã tồn tại",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(MemberNotFoundException.class)
  ResponseEntity<ProblemDetail> handleMemberNotFoundException(
      MemberNotFoundException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.NOT_FOUND,
        "MEMBER_NOT_FOUND",
        "Không tìm thấy thành viên",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(MemberChangeNotAllowedException.class)
  ResponseEntity<ProblemDetail> handleMemberChangeNotAllowedException(
      MemberChangeNotAllowedException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.FORBIDDEN,
        "MEMBER_CHANGE_NOT_ALLOWED",
        "Không được phép thay đổi thành viên",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(LastOwnerRequiredException.class)
  ResponseEntity<ProblemDetail> handleLastOwnerRequiredException(
      LastOwnerRequiredException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.CONFLICT,
        "LAST_OWNER_REQUIRED",
        "Cần chủ sở hữu hoạt động",
        exception.getMessage(),
        response,
        List.of());
  }

  @ExceptionHandler(MemberStateConflictException.class)
  ResponseEntity<ProblemDetail> handleMemberStateConflictException(
      MemberStateConflictException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.CONFLICT,
        "MEMBER_STATE_CONFLICT",
        "Trạng thái thành viên không phù hợp",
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
