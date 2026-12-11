package com.ems.teachmate.attempt.presentation.exception;

import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.presentation.controller.AttemptController;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(assignableTypes = AttemptController.class)
class AttemptExceptionHandler {

  @ExceptionHandler(AttemptException.class)
  ProblemDetail attempt(AttemptException exception, HttpServletResponse response) {
    HttpStatus status =
        switch (exception.error()) {
          case ASSESSMENT_ACCESS_DENIED -> HttpStatus.FORBIDDEN;
          case ASSIGNMENT_NOT_FOUND, ATTEMPT_NOT_FOUND, ATTEMPT_ITEM_NOT_FOUND ->
              HttpStatus.NOT_FOUND;
          case ATTEMPT_WINDOW_CLOSED,
              ATTEMPT_LIMIT_EXCEEDED,
              ATTEMPT_CONFLICT,
              ATTEMPT_NOT_IN_PROGRESS ->
              HttpStatus.CONFLICT;
          case ANSWER_INVALID, ANSWER_TYPE_UNSUPPORTED, REVIEW_INVALID ->
              HttpStatus.UNPROCESSABLE_CONTENT;
          case ATTEMPT_SNAPSHOT_UNAVAILABLE -> HttpStatus.INTERNAL_SERVER_ERROR;
        };
    String message = AttemptMessages.of(exception.error());
    ProblemDetail detail = problem(status, exception.error().name(), message, response);
    if (exception.field() != null) {
      detail.setProperty(
          "errors",
          List.of(Map.of("field", exception.field(), "code", "INVALID_VALUE", "message", message)));
    }
    return detail;
  }

  @ExceptionHandler({
    HttpMessageNotReadableException.class,
    MethodArgumentTypeMismatchException.class
  })
  ProblemDetail malformed(HttpServletResponse response) {
    return problem(
        HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Dữ liệu không đúng định dạng.", response);
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ProblemDetail validation(
      MethodArgumentNotValidException exception, HttpServletResponse response) {
    ProblemDetail detail =
        problem(
            HttpStatus.UNPROCESSABLE_CONTENT,
            "VALIDATION_ERROR",
            "Vui lòng kiểm tra yêu cầu bắt đầu bài.",
            response);
    detail.setProperty(
        "errors",
        exception.getBindingResult().getFieldErrors().stream()
            .map(
                error ->
                    Map.of(
                        "field",
                        "/" + error.getField(),
                        "code",
                        "INVALID_VALUE",
                        "message",
                        "Vui lòng cung cấp lần giao bài."))
            .toList());
    return detail;
  }

  private ProblemDetail problem(
      HttpStatus status, String code, String message, HttpServletResponse response) {
    ProblemDetail detail = ProblemDetail.forStatusAndDetail(status, message);
    detail.setTitle("Không thể xử lý yêu cầu bài làm");
    detail.setType(
        URI.create("https://teachmate.example/problems/" + code.toLowerCase(Locale.ROOT)));
    detail.setProperty("code", code);
    detail.setProperty("correlationId", response.getHeader("X-Correlation-ID"));
    return detail;
  }
}
