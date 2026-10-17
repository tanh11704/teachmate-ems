package com.ems.teachmate.questionbank.presentation.exception;

import com.ems.teachmate.questionbank.domain.exception.InvalidQuestionAnswerException;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.questionbank.domain.exception.QuestionNotFoundException;
import com.ems.teachmate.questionbank.domain.exception.QuestionNotReadyException;
import com.ems.teachmate.questionbank.domain.exception.QuestionVersionConflictException;
import com.ems.teachmate.questionbank.domain.exception.UnsupportedQuestionVisibilityException;
import com.ems.teachmate.questionbank.presentation.controller.QuestionMetadataController;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = QuestionMetadataController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
class QuestionExceptionHandler {
  @ExceptionHandler(InvalidQuestionAnswerException.class)
  ResponseEntity<ProblemDetail> invalidAnswer(
      InvalidQuestionAnswerException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.UNPROCESSABLE_CONTENT,
        "INVALID_QUESTION_ANSWER",
        "Cấu hình đáp án không hợp lệ",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(QuestionNotFoundException.class)
  ResponseEntity<ProblemDetail> notFound(
      QuestionNotFoundException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.NOT_FOUND,
        "QUESTION_NOT_FOUND",
        "Không tìm thấy câu hỏi",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(QuestionAccessDeniedException.class)
  ResponseEntity<ProblemDetail> accessDenied(
      QuestionAccessDeniedException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.FORBIDDEN,
        "QUESTION_ACCESS_DENIED",
        "Không có quyền với ngân hàng câu hỏi",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(QuestionNotReadyException.class)
  ResponseEntity<ProblemDetail> notReady(
      QuestionNotReadyException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.CONFLICT,
        "QUESTION_NOT_READY",
        "Câu hỏi chưa sẵn sàng",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(QuestionVersionConflictException.class)
  ResponseEntity<ProblemDetail> versionConflict(
      QuestionVersionConflictException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.CONFLICT,
        "QUESTION_VERSION_CONFLICT",
        "Câu hỏi đã thay đổi",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(UnsupportedQuestionVisibilityException.class)
  ResponseEntity<ProblemDetail> unsupportedVisibility(
      UnsupportedQuestionVisibilityException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.UNPROCESSABLE_CONTENT,
        "LICENSE_ENTITLEMENT_REQUIRED",
        "Không thể tự cấp nội dung có bản quyền",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ProblemDetail> validation(
      MethodArgumentNotValidException exception, HttpServletResponse response) {
    ResponseEntity<ProblemDetail> result =
        problem(
            HttpStatus.UNPROCESSABLE_CONTENT,
            "VALIDATION_ERROR",
            "Metadata câu hỏi không hợp lệ",
            "Vui lòng kiểm tra nội dung, thời gian dự kiến và các metadata đã nhập.",
            response);
    result
        .getBody()
        .setProperty(
            "errors",
            exception.getBindingResult().getFieldErrors().stream()
                .map(
                    error ->
                        new FieldViolation(
                            "/" + error.getField().replace('.', '/'),
                            validationCode(error.getCode()),
                            "Giá trị không hợp lệ."))
                .toList());
    return result;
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

  private String validationCode(String annotation) {
    return switch (annotation == null ? "" : annotation) {
      case "NotBlank", "NotNull" -> "REQUIRED";
      case "Size" -> "INVALID_LENGTH";
      case "Min", "Max" -> "OUT_OF_RANGE";
      default -> "INVALID_VALUE";
    };
  }

  private record FieldViolation(String field, String code, String message) {}
}
