package com.ems.teachmate.attempt.presentation.exception;

import com.ems.teachmate.attempt.domain.exception.AnswerVersionConflict;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.AnswerValue;
import com.ems.teachmate.attempt.domain.model.AttemptAnswer;
import com.ems.teachmate.attempt.presentation.controller.AssignmentRegradeController;
import com.ems.teachmate.attempt.presentation.controller.AssignmentResultController;
import com.ems.teachmate.attempt.presentation.controller.AttemptController;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.time.Instant;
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

@RestControllerAdvice(
    assignableTypes = {
      AttemptController.class,
      AssignmentResultController.class,
      AssignmentRegradeController.class
    })
class AttemptExceptionHandler {

  @ExceptionHandler(AttemptException.class)
  ProblemDetail attempt(AttemptException exception, HttpServletResponse response) {
    HttpStatus status =
        switch (exception.error()) {
          case ASSESSMENT_ACCESS_DENIED, GUARDIAN_CONSENT_REQUIRED -> HttpStatus.FORBIDDEN;
          case ASSIGNMENT_NOT_FOUND,
              ATTEMPT_NOT_FOUND,
              ATTEMPT_ITEM_NOT_FOUND,
              QUESTION_FEEDBACK_NOT_FOUND,
              REGRADE_QUESTION_NOT_FOUND ->
              HttpStatus.NOT_FOUND;
          case ATTEMPT_WINDOW_CLOSED,
              ATTEMPT_LIMIT_EXCEEDED,
              ATTEMPT_CONFLICT,
              ANSWER_VERSION_CONFLICT,
              ATTEMPT_DEADLINE_PASSED,
              SUBMISSION_ANSWERS_CHANGED,
              ATTEMPT_NOT_IN_PROGRESS,
              ATTEMPT_NOT_SUBMITTED,
              FEEDBACK_RELEASE_NOT_MANUAL,
              QUESTION_FEEDBACK_CLOSED,
              QUESTION_FEEDBACK_ALREADY_SUBMITTED ->
              HttpStatus.CONFLICT;
          case ANSWER_INVALID,
              ANSWER_TYPE_UNSUPPORTED,
              REVIEW_INVALID,
              SUBMISSION_INVALID,
              QUESTION_FEEDBACK_INVALID,
              REGRADE_INVALID,
              REGRADE_VERSION_INVALID,
              REGRADE_KEY_INCOMPATIBLE,
              REGRADE_TYPE_UNSUPPORTED ->
              HttpStatus.UNPROCESSABLE_CONTENT;
          case SUBMISSION_KEY_INVALID -> HttpStatus.BAD_REQUEST;
          case ATTEMPT_SNAPSHOT_UNAVAILABLE -> HttpStatus.INTERNAL_SERVER_ERROR;
        };
    String message =
        switch (exception.field()) {
          case "/expectedVersion" ->
              "Vui lòng cung cấp phiên bản câu trả lời là số nguyên không âm.";
          case "/category" -> "Vui lòng chọn loại phản hồi hợp lệ.";
          case "/comment" -> "Vui lòng nhập nội dung phản hồi từ 1 đến 1000 ký tự.";
          case "/note" -> "Ghi chú được dài tối đa 500 ký tự.";
          case null, default -> AttemptMessages.of(exception.error());
        };
    ProblemDetail detail = problem(status, exception.error().name(), message, response);
    if (exception instanceof AnswerVersionConflict conflict) {
      AttemptAnswer current = conflict.current();
      detail.setProperty(
          "currentAnswer",
          current == null
              ? new CurrentAnswer(0, null, null)
              : new CurrentAnswer(current.version(), current.answer(), current.updatedAt()));
    }
    if (exception.field() != null) {
      detail.setProperty(
          "errors",
          List.of(Map.of("field", exception.field(), "code", "INVALID_VALUE", "message", message)));
    }
    return detail;
  }

  @JsonInclude(JsonInclude.Include.ALWAYS)
  private record CurrentAnswer(int version, AnswerValue answer, Instant savedAt) {}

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
            "Vui lòng kiểm tra thông tin đã nhập.",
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
                        error.getDefaultMessage() == null
                            ? "Giá trị không hợp lệ."
                            : error.getDefaultMessage()))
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
