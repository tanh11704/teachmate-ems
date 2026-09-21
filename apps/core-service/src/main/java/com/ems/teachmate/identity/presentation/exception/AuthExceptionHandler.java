package com.ems.teachmate.identity.presentation.exception;

import com.ems.teachmate.identity.domain.exception.DuplicateAccountException;
import com.ems.teachmate.identity.domain.exception.InvalidCredentialsException;
import com.ems.teachmate.identity.domain.exception.InvalidPasswordException;
import com.ems.teachmate.identity.presentation.controller.AuthController;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = AuthController.class)
class AuthExceptionHandler {
  @ExceptionHandler(InvalidCredentialsException.class)
  ResponseEntity<ProblemDetail> invalidCredentials(HttpServletResponse response) {
    return problem(
        HttpStatus.UNAUTHORIZED,
        "INVALID_CREDENTIALS",
        "Thông tin đăng nhập không hợp lệ",
        "Email hoặc mật khẩu không đúng với không gian làm việc đã chọn.",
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

  @ExceptionHandler(InvalidPasswordException.class)
  ResponseEntity<ProblemDetail> invalidPassword(HttpServletResponse response) {
    return problem(
        HttpStatus.UNPROCESSABLE_ENTITY,
        "INVALID_PASSWORD",
        "Mật khẩu không hợp lệ",
        "Mật khẩu phải có ít nhất 12 ký tự và không vượt quá 72 byte UTF-8.",
        response);
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ProblemDetail> validation(HttpServletResponse response) {
    return problem(
        HttpStatus.UNPROCESSABLE_ENTITY,
        "VALIDATION_ERROR",
        "Dữ liệu không hợp lệ",
        "Vui lòng kiểm tra lại các trường bắt buộc và định dạng dữ liệu.",
        response);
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
    var detail = ProblemDetail.forStatusAndDetail(status, message);
    detail.setType(URI.create("https://teachmate.example/problems/" + code.toLowerCase()));
    detail.setTitle(title);
    detail.setProperty("code", code);
    detail.setProperty("correlationId", response.getHeader("X-Correlation-ID"));
    return ResponseEntity.status(status).body(detail);
  }
}
