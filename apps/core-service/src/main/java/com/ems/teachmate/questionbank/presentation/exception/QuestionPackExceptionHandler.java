package com.ems.teachmate.questionbank.presentation.exception;

import com.ems.teachmate.media.domain.exception.MediaAccessDeniedException;
import com.ems.teachmate.media.domain.exception.MediaNotFoundException;
import com.ems.teachmate.media.domain.exception.MediaStorageException;
import com.ems.teachmate.observability.CorrelationIdFilter;
import com.ems.teachmate.platform.upload.InvalidFileUploadException;
import com.ems.teachmate.questionbank.domain.exception.QuestionPackException;
import com.ems.teachmate.questionbank.domain.exception.QuestionPackException.Violation;
import com.ems.teachmate.questionbank.presentation.controller.QuestionPackController;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

@RestControllerAdvice(assignableTypes = QuestionPackController.class)
@Order(0)
class QuestionPackExceptionHandler {
  @ExceptionHandler(QuestionPackException.class)
  ResponseEntity<ProblemDetail> pack(QuestionPackException error, HttpServletRequest request) {
    HttpStatus status =
        switch (error.kind()) {
          case NOT_FOUND -> HttpStatus.NOT_FOUND;
          case CONFLICT -> HttpStatus.CONFLICT;
          case VALIDATION -> HttpStatus.UNPROCESSABLE_CONTENT;
        };
    return problem(status, error.code(), error.getMessage(), error.errors(), request);
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ProblemDetail> validation(
      MethodArgumentNotValidException error, HttpServletRequest request) {
    List<Violation> errors =
        error.getBindingResult().getFieldErrors().stream()
            .map(QuestionPackExceptionHandler::fieldViolation)
            .toList();
    return problem(
        HttpStatus.UNPROCESSABLE_CONTENT,
        "PACK_VALIDATION_ERROR",
        "Vui lòng kiểm tra các trường của gói câu hỏi.",
        errors,
        request);
  }

  @ExceptionHandler(HandlerMethodValidationException.class)
  ResponseEntity<ProblemDetail> parameters(
      HandlerMethodValidationException error, HttpServletRequest request) {
    List<Violation> errors =
        error.getParameterValidationResults().stream()
            .flatMap(
                result ->
                    result instanceof ParameterErrors binding
                        ? binding.getFieldErrors().stream()
                            .map(QuestionPackExceptionHandler::fieldViolation)
                        : Stream.of(
                            new Violation(
                                "/" + result.getMethodParameter().getParameterName(),
                                "INVALID_VALUE",
                                "Tham số không hợp lệ.")))
            .toList();
    return problem(
        HttpStatus.UNPROCESSABLE_CONTENT,
        "PACK_VALIDATION_ERROR",
        "Vui lòng kiểm tra lại tham số.",
        errors,
        request);
  }

  private static Violation fieldViolation(FieldError field) {
    return new Violation(
        "/" + field.getField().replace("[", "/").replace("]", "").replace(".", "/"),
        "INVALID_VALUE",
        "Giá trị bắt buộc hoặc không hợp lệ.");
  }

  @ExceptionHandler({
    HttpMessageNotReadableException.class,
    MissingServletRequestParameterException.class,
    MissingServletRequestPartException.class
  })
  ResponseEntity<ProblemDetail> malformed(HttpServletRequest request) {
    return problem(
        HttpStatus.BAD_REQUEST,
        "INVALID_REQUEST",
        "Yêu cầu không đúng định dạng.",
        List.of(),
        request);
  }

  @ExceptionHandler(MediaNotFoundException.class)
  ResponseEntity<ProblemDetail> missingCover(HttpServletRequest request) {
    return problem(
        HttpStatus.NOT_FOUND, "MEDIA_NOT_FOUND", "Không tìm thấy ảnh bìa.", List.of(), request);
  }

  @ExceptionHandler(MediaAccessDeniedException.class)
  ResponseEntity<ProblemDetail> deniedCover(HttpServletRequest request) {
    return problem(
        HttpStatus.FORBIDDEN,
        "ACCESS_DENIED",
        "Bạn không có quyền truy cập ảnh bìa.",
        List.of(),
        request);
  }

  @ExceptionHandler(InvalidFileUploadException.class)
  ResponseEntity<ProblemDetail> invalidCover(
      InvalidFileUploadException error, HttpServletRequest request) {
    return problem(
        HttpStatus.UNPROCESSABLE_CONTENT,
        error.code(),
        error.getMessage(),
        List.of(new Violation("/file", error.code(), error.getMessage())),
        request);
  }

  @ExceptionHandler(MediaStorageException.class)
  ResponseEntity<ProblemDetail> coverUnavailable(HttpServletRequest request) {
    return problem(
        HttpStatus.SERVICE_UNAVAILABLE,
        "MEDIA_STORAGE_UNAVAILABLE",
        "Kho ảnh tạm thời không khả dụng. Vui lòng thử lại.",
        List.of(),
        request);
  }

  private static ResponseEntity<ProblemDetail> problem(
      HttpStatus status,
      String code,
      String detail,
      List<Violation> errors,
      HttpServletRequest request) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setType(
        URI.create("https://teachmate.example/problems/" + code.toLowerCase(Locale.ROOT)));
    problem.setTitle("Không thể xử lý yêu cầu về gói câu hỏi");
    problem.setProperty("code", code);
    problem.setProperty("correlationId", request.getAttribute(CorrelationIdFilter.ATTRIBUTE));
    if (!errors.isEmpty()) problem.setProperty("errors", errors);
    return ResponseEntity.status(status).body(problem);
  }
}
