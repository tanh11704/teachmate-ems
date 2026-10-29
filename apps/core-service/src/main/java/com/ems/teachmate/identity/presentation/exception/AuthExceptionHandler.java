package com.ems.teachmate.identity.presentation.exception;

import com.ems.teachmate.identity.domain.exception.DuplicateAccountException;
import com.ems.teachmate.identity.domain.exception.EmailVerificationRequiredException;
import com.ems.teachmate.identity.domain.exception.InvalidAuthorizationCodeException;
import com.ems.teachmate.identity.domain.exception.InvalidCredentialsException;
import com.ems.teachmate.identity.domain.exception.InvalidEmailVerificationException;
import com.ems.teachmate.identity.domain.exception.InvalidExternalIdentityException;
import com.ems.teachmate.identity.domain.exception.InvalidPasswordException;
import com.ems.teachmate.identity.domain.exception.InvalidPermissionAssignmentException;
import com.ems.teachmate.identity.domain.exception.InvalidRefreshTokenException;
import com.ems.teachmate.identity.domain.exception.PortalAccessDeniedException;
import com.ems.teachmate.identity.domain.exception.RefreshTokenConcurrencyException;
import com.ems.teachmate.identity.infrastructure.security.web.RefreshTokenCookieFactory;
import com.ems.teachmate.identity.presentation.controller.AuthController;
import com.ems.teachmate.identity.presentation.controller.RbacController;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

@RestControllerAdvice(assignableTypes = {AuthController.class, RbacController.class})
@RequiredArgsConstructor
class AuthExceptionHandler {
  private final RefreshTokenCookieFactory refreshCookies;

  @ExceptionHandler(RefreshTokenConcurrencyException.class)
  ResponseEntity<ProblemDetail> refreshTokenConcurrency(HttpServletResponse response) {
    // Không xóa cookie: request song song vừa thắng đã gửi cookie mới cho trình duyệt.
    return problem(
        HttpStatus.CONFLICT,
        "REFRESH_TOKEN_CONCURRENTLY_USED",
        "Phiên đăng nhập đã được làm mới",
        "Một yêu cầu khác vừa làm mới phiên này. Vui lòng thử lại.",
        response);
  }

  @ExceptionHandler(InvalidRefreshTokenException.class)
  ResponseEntity<ProblemDetail> invalidRefreshToken(HttpServletResponse response) {
    response.addHeader(HttpHeaders.SET_COOKIE, refreshCookies.clear().toString());
    return problem(
        HttpStatus.UNAUTHORIZED,
        "INVALID_REFRESH_TOKEN",
        "Phiên đăng nhập đã hết hạn",
        "Vui lòng đăng nhập lại để tiếp tục.",
        response);
  }

  @ExceptionHandler(InvalidPermissionAssignmentException.class)
  ResponseEntity<ProblemDetail> invalidPermissionAssignment(
      InvalidPermissionAssignmentException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.UNPROCESSABLE_CONTENT,
        "INVALID_PERMISSION_ASSIGNMENT",
        "Cấu hình quyền không hợp lệ",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(InvalidExternalIdentityException.class)
  ResponseEntity<ProblemDetail> invalidGoogleIdentity(HttpServletResponse response) {
    return problem(
        HttpStatus.UNAUTHORIZED,
        "INVALID_GOOGLE_IDENTITY",
        "Không thể đăng nhập bằng Google",
        "Thông tin xác thực Google không hợp lệ hoặc dịch vụ chưa được cấu hình.",
        response);
  }

  @ExceptionHandler(InvalidCredentialsException.class)
  ResponseEntity<ProblemDetail> invalidCredentials(HttpServletResponse response) {
    return problem(
        HttpStatus.UNAUTHORIZED,
        "INVALID_CREDENTIALS",
        "Thông tin đăng nhập không hợp lệ",
        "Email hoặc mật khẩu không đúng.",
        response);
  }

  @ExceptionHandler(InvalidAuthorizationCodeException.class)
  ResponseEntity<ProblemDetail> invalidAuthorizationCode(HttpServletResponse response) {
    return problem(
        HttpStatus.UNAUTHORIZED,
        "INVALID_AUTHORIZATION_CODE",
        "Mã đăng nhập không hợp lệ",
        "Mã đăng nhập đã hết hạn, đã được sử dụng hoặc không thuộc cổng này.",
        response);
  }

  @ExceptionHandler(PortalAccessDeniedException.class)
  ResponseEntity<ProblemDetail> portalAccessDenied(HttpServletResponse response) {
    return problem(
        HttpStatus.FORBIDDEN,
        "PORTAL_ACCESS_DENIED",
        "Không có quyền truy cập cổng",
        "Tài khoản không có vai trò phù hợp hoặc địa chỉ chuyển tiếp không được phép.",
        response);
  }

  @ExceptionHandler(DuplicateAccountException.class)
  ResponseEntity<ProblemDetail> duplicate(HttpServletResponse response) {
    return problem(
        HttpStatus.CONFLICT,
        "ACCOUNT_UNAVAILABLE",
        "Không thể tạo tài khoản",
        "Email này không thể dùng để tạo tài khoản mới.",
        response);
  }

  @ExceptionHandler(InvalidEmailVerificationException.class)
  ResponseEntity<ProblemDetail> invalidEmailVerification(HttpServletResponse response) {
    return problem(
        HttpStatus.UNPROCESSABLE_CONTENT,
        "INVALID_EMAIL_VERIFICATION",
        "Liên kết xác minh không hợp lệ",
        "Liên kết đã hết hạn, đã được sử dụng hoặc mật khẩu không khớp với lần đăng ký này. Hãy yêu cầu gửi lại email xác minh.",
        response);
  }

  @ExceptionHandler(EmailVerificationRequiredException.class)
  ResponseEntity<ProblemDetail> emailVerificationRequired(HttpServletResponse response) {
    return problem(
        HttpStatus.UNPROCESSABLE_CONTENT,
        "EMAIL_VERIFICATION_REQUIRED",
        "Cần xác minh email",
        "Vui lòng xác minh email bằng mật khẩu hiện có trước khi liên kết Google. Hãy yêu cầu gửi lại email xác minh.",
        response);
  }

  @ExceptionHandler(InvalidPasswordException.class)
  ResponseEntity<ProblemDetail> invalidPassword(HttpServletResponse response) {
    return problem(
        HttpStatus.UNPROCESSABLE_CONTENT,
        "INVALID_PASSWORD",
        "Mật khẩu không hợp lệ",
        "Mật khẩu phải có ít nhất 12 ký tự và không vượt quá 72 byte UTF-8.",
        response,
        List.of(new FieldViolation("/password", "INVALID_LENGTH", "Mật khẩu không hợp lệ.")));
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
        "Vui lòng kiểm tra lại các trường bắt buộc và định dạng dữ liệu.",
        response,
        errors);
  }

  @ExceptionHandler(HandlerMethodValidationException.class)
  ResponseEntity<ProblemDetail> parameterValidation(
      HandlerMethodValidationException exception, HttpServletResponse response) {
    List<FieldViolation> errors =
        exception.getParameterValidationResults().stream()
            .map(
                result ->
                    new FieldViolation(
                        "/" + result.getMethodParameter().getParameterName(),
                        "INVALID_VALUE",
                        "Giá trị không hợp lệ."))
            .toList();
    return problem(
        HttpStatus.UNPROCESSABLE_CONTENT,
        "VALIDATION_ERROR",
        "Dữ liệu không hợp lệ",
        "Vui lòng kiểm tra lại định dạng và giới hạn dữ liệu.",
        response,
        errors);
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ResponseEntity<ProblemDetail> invalidJson(HttpServletResponse response) {
    return problem(
        HttpStatus.BAD_REQUEST,
        "INVALID_JSON",
        "Nội dung yêu cầu không hợp lệ",
        "Không thể đọc nội dung JSON hoặc giá trị không được hỗ trợ.",
        response);
  }

  private ResponseEntity<ProblemDetail> problem(
      HttpStatus status, String code, String title, String message, HttpServletResponse response) {
    ProblemDetail detail = ProblemDetail.forStatusAndDetail(status, message);
    detail.setType(URI.create("https://teachmate.example/problems/" + code.toLowerCase()));
    detail.setTitle(title);
    detail.setProperty("code", code);
    detail.setProperty("correlationId", response.getHeader("X-Correlation-ID"));
    return ResponseEntity.status(status).body(detail);
  }

  private ResponseEntity<ProblemDetail> problem(
      HttpStatus status,
      String code,
      String title,
      String message,
      HttpServletResponse response,
      List<FieldViolation> errors) {
    ResponseEntity<ProblemDetail> result = problem(status, code, title, message, response);
    result.getBody().setProperty("errors", errors);
    return result;
  }

  private static String validationCode(String annotation) {
    return switch (annotation == null ? "" : annotation) {
      case "NotBlank", "NotNull" -> "REQUIRED";
      case "Email" -> "INVALID_FORMAT";
      case "Size" -> "INVALID_LENGTH";
      default -> "INVALID_VALUE";
    };
  }

  record FieldViolation(String field, String code, String message) {}
}
