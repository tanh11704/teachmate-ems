package com.ems.teachmate.platform.presentation;

import com.ems.teachmate.observability.CorrelationIdFilter;
import com.ems.teachmate.platform.upload.InvalidFileUploadException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.net.URI;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
public class ApiProtectionExceptionHandler {
  private static final Logger log = LoggerFactory.getLogger(ApiProtectionExceptionHandler.class);

  @ExceptionHandler(InvalidFileUploadException.class)
  ResponseEntity<ProblemDetail> invalidFile(
      InvalidFileUploadException exception, HttpServletRequest request) {
    return problem(
        HttpStatus.UNPROCESSABLE_CONTENT,
        exception.code(),
        "Tệp tải lên không hợp lệ",
        exception.getMessage(),
        request);
  }

  @ExceptionHandler(MaxUploadSizeExceededException.class)
  ResponseEntity<ProblemDetail> uploadTooLarge(HttpServletRequest request) {
    return problem(
        HttpStatus.CONTENT_TOO_LARGE,
        "FILE_TOO_LARGE",
        "Tệp tải lên quá lớn",
        "Tệp tải lên vượt quá dung lượng cho phép.",
        request);
  }

  @ExceptionHandler({
    MethodArgumentTypeMismatchException.class,
    MissingRequestHeaderException.class
  })
  ResponseEntity<ProblemDetail> invalidRequest(Exception exception, HttpServletRequest request) {
    return problem(
        HttpStatus.BAD_REQUEST,
        "INVALID_REQUEST",
        "Yêu cầu không hợp lệ",
        "Tham số hoặc header của yêu cầu không đúng định dạng.",
        request);
  }

  @ExceptionHandler(ConstraintViolationException.class)
  ResponseEntity<ProblemDetail> constraintViolation(
      ConstraintViolationException exception, HttpServletRequest request) {
    List<FieldViolation> errors =
        exception.getConstraintViolations().stream()
            .map(
                violation ->
                    new FieldViolation(
                        "/" + violation.getPropertyPath().toString().replace('.', '/'),
                        "INVALID_VALUE",
                        "Giá trị không hợp lệ."))
            .toList();
    ResponseEntity<ProblemDetail> response =
        problem(
            HttpStatus.UNPROCESSABLE_CONTENT,
            "VALIDATION_ERROR",
            "Dữ liệu không hợp lệ",
            "Vui lòng kiểm tra lại dữ liệu đã gửi.",
            request);
    response.getBody().setProperty("errors", errors);
    return response;
  }

  @ExceptionHandler(AccessDeniedException.class)
  ResponseEntity<ProblemDetail> accessDenied(HttpServletRequest request) {
    return problem(
        HttpStatus.FORBIDDEN,
        "ACCESS_DENIED",
        "Không có quyền truy cập",
        "Bạn không có quyền thực hiện thao tác này.",
        request);
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<ProblemDetail> unexpected(Exception exception, HttpServletRequest request) {
    log.error(
        "Unhandled API error; correlationId={}",
        request.getAttribute(CorrelationIdFilter.ATTRIBUTE),
        exception);
    return problem(
        HttpStatus.INTERNAL_SERVER_ERROR,
        "INTERNAL_ERROR",
        "Không thể xử lý yêu cầu",
        "Hệ thống đang gặp sự cố. Vui lòng thử lại sau.",
        request);
  }

  private ResponseEntity<ProblemDetail> problem(
      HttpStatus status, String code, String title, String detail, HttpServletRequest request) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setType(URI.create("https://teachmate.example/problems/" + code.toLowerCase()));
    problem.setTitle(title);
    problem.setProperty("code", code);
    problem.setProperty("correlationId", request.getAttribute(CorrelationIdFilter.ATTRIBUTE));
    return ResponseEntity.status(status).body(problem);
  }

  record FieldViolation(String field, String code, String message) {}
}
