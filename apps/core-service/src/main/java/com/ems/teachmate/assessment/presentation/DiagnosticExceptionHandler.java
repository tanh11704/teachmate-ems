package com.ems.teachmate.assessment.presentation;

import com.ems.teachmate.assessment.domain.DiagnosticException;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice(assignableTypes = DiagnosticController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
class DiagnosticExceptionHandler {
  @ExceptionHandler(DiagnosticException.class)
  ResponseEntity<ProblemDetail> business(
      DiagnosticException exception, HttpServletResponse response) {
    HttpStatus status =
        switch (exception.code()) {
          case "ENROLLMENT_INTEGRATION_PENDING" -> HttpStatus.SERVICE_UNAVAILABLE;
          case "DIAGNOSTIC_ACCESS_DENIED" -> HttpStatus.FORBIDDEN;
          case "DIAGNOSTIC_NOT_FOUND" -> HttpStatus.NOT_FOUND;
          case "INVALID_DIAGNOSTIC_ANSWERS", "INVALID_DIAGNOSTIC_SCOPE" ->
              HttpStatus.UNPROCESSABLE_CONTENT;
          default -> HttpStatus.CONFLICT;
        };
    ResponseEntity<ProblemDetail> result =
        problem(status, exception.code(), exception.getMessage(), response);
    if (status == HttpStatus.UNPROCESSABLE_CONTENT)
      result
          .getBody()
          .setProperty(
              "errors",
              java.util.List.of(
                  new Violation(
                      exception.code().equals("INVALID_DIAGNOSTIC_SCOPE")
                          ? "/concepts"
                          : "/answers",
                      "INVALID_VALUE",
                      exception.getMessage())));
    return result;
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ProblemDetail> validation(
      MethodArgumentNotValidException exception, HttpServletResponse response) {
    ResponseEntity<ProblemDetail> result =
        problem(
            HttpStatus.UNPROCESSABLE_CONTENT,
            "VALIDATION_ERROR",
            "Vui lòng kiểm tra dữ liệu chẩn đoán.",
            response);
    result
        .getBody()
        .setProperty(
            "errors",
            exception.getBindingResult().getFieldErrors().stream()
                .map(
                    e ->
                        new Violation(
                            "/" + e.getField().replace('.', '/'),
                            "INVALID_VALUE",
                            "Giá trị không hợp lệ."))
                .toList());
    return result;
  }

  private ResponseEntity<ProblemDetail> problem(
      HttpStatus status, String code, String message, HttpServletResponse response) {
    ProblemDetail body = ProblemDetail.forStatusAndDetail(status, message);
    body.setTitle("Không thể thực hiện chẩn đoán");
    body.setType(
        URI.create(
            "https://teachmate.example/problems/" + code.toLowerCase(java.util.Locale.ROOT)));
    body.setProperty("code", code);
    body.setProperty("correlationId", response.getHeader("X-Correlation-ID"));
    return ResponseEntity.status(status).body(body);
  }

  record Violation(String field, String code, String message) {}
}
