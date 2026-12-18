package com.ems.teachmate.telemetry.presentation.exception;

import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.telemetry.presentation.controller.TelemetryController;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Order(Ordered.LOWEST_PRECEDENCE - 1)
@RestControllerAdvice(assignableTypes = TelemetryController.class)
class TelemetryExceptionHandler {
  @ExceptionHandler(HttpMessageNotReadableException.class)
  ProblemDetail malformed(HttpServletResponse response) {
    return problem(
        HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Dữ liệu không đúng định dạng.", response);
  }

  @ExceptionHandler(InvalidTelemetryBatch.class)
  ProblemDetail invalidBatch(HttpServletResponse response) {
    String message = "Vui lòng gửi mảng có từ 1 đến 100 sự kiện.";
    ProblemDetail detail =
        problem(HttpStatus.UNPROCESSABLE_CONTENT, "TELEMETRY_BATCH_INVALID", message, response);
    detail.setProperty(
        "errors", List.of(Map.of("field", "/events", "code", "INVALID_VALUE", "message", message)));
    return detail;
  }

  @ExceptionHandler(AttemptException.class)
  ProblemDetail attemptAccess(AttemptException exception, HttpServletResponse response) {
    return switch (exception.error()) {
      case ASSESSMENT_ACCESS_DENIED ->
          problem(
              HttpStatus.FORBIDDEN,
              "ASSESSMENT_ACCESS_DENIED",
              "Bạn không có quyền truy cập bài làm.",
              response);
      default ->
          problem(
              HttpStatus.INTERNAL_SERVER_ERROR,
              "INTERNAL_ERROR",
              "Không thể xử lý yêu cầu. Vui lòng thử lại.",
              response);
    };
  }

  private ProblemDetail problem(
      HttpStatus status, String code, String message, HttpServletResponse response) {
    ProblemDetail detail = ProblemDetail.forStatusAndDetail(status, message);
    detail.setTitle("Không thể tiếp nhận dữ liệu telemetry");
    detail.setType(
        URI.create(
            "https://teachmate.example/problems/"
                + code.toLowerCase(Locale.ROOT).replace('_', '-')));
    detail.setProperty("code", code);
    detail.setProperty("correlationId", response.getHeader("X-Correlation-ID"));
    return detail;
  }
}
