package com.ems.teachmate.marketplace.presentation.exception;

import com.ems.teachmate.marketplace.domain.exception.QuestionPackListingException;
import com.ems.teachmate.marketplace.domain.exception.QuestionPackListingException.Violation;
import com.ems.teachmate.marketplace.presentation.controller.QuestionPackCatalogController;
import com.ems.teachmate.marketplace.presentation.controller.QuestionPackListingController;
import com.ems.teachmate.media.domain.exception.MediaNotFoundException;
import com.ems.teachmate.media.domain.exception.MediaStorageException;
import com.ems.teachmate.observability.CorrelationIdFilter;
import com.ems.teachmate.questionbank.domain.exception.QuestionPackException;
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

@RestControllerAdvice(
    assignableTypes = {QuestionPackListingController.class, QuestionPackCatalogController.class})
@Order(0)
class QuestionPackListingExceptionHandler {
  @ExceptionHandler(QuestionPackListingException.class)
  ResponseEntity<ProblemDetail> listing(
      QuestionPackListingException error, HttpServletRequest request) {
    HttpStatus status =
        switch (error.kind()) {
          case NOT_FOUND -> HttpStatus.NOT_FOUND;
          case BAD_REQUEST -> HttpStatus.BAD_REQUEST;
          case CONFLICT -> HttpStatus.CONFLICT;
          case FORBIDDEN -> HttpStatus.FORBIDDEN;
          case VALIDATION -> HttpStatus.UNPROCESSABLE_CONTENT;
        };
    return problem(status, error.code(), error.getMessage(), error.errors(), request);
  }

  @ExceptionHandler(QuestionPackException.class)
  ResponseEntity<ProblemDetail> draft(QuestionPackException error, HttpServletRequest request) {
    HttpStatus status =
        switch (error.kind()) {
          case NOT_FOUND -> HttpStatus.NOT_FOUND;
          case CONFLICT -> HttpStatus.CONFLICT;
          case VALIDATION -> HttpStatus.UNPROCESSABLE_CONTENT;
        };
    return problem(
        status,
        error.code(),
        error.getMessage(),
        error.errors().stream()
            .map(item -> new Violation(item.field(), item.code(), item.message()))
            .toList(),
        request);
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ProblemDetail> validation(
      MethodArgumentNotValidException error, HttpServletRequest request) {
    return validation(
        error.getBindingResult().getFieldErrors().stream()
            .map(QuestionPackListingExceptionHandler::fieldViolation)
            .toList(),
        request);
  }

  @ExceptionHandler(HandlerMethodValidationException.class)
  ResponseEntity<ProblemDetail> parameters(
      HandlerMethodValidationException error, HttpServletRequest request) {
    return validation(
        error.getParameterValidationResults().stream()
            .flatMap(
                result ->
                    result instanceof ParameterErrors binding
                        ? binding.getFieldErrors().stream()
                            .map(QuestionPackListingExceptionHandler::fieldViolation)
                        : Stream.of(
                            new Violation(
                                "/" + result.getMethodParameter().getParameterName(),
                                "INVALID_VALUE",
                                "Tham số không hợp lệ.")))
            .toList(),
        request);
  }

  private static Violation fieldViolation(FieldError field) {
    return new Violation(
        "/" + field.getField().replace("[", "/").replace("]", "").replace(".", "/"),
        "INVALID_VALUE",
        "Giá trị bắt buộc hoặc không hợp lệ.");
  }

  private static ResponseEntity<ProblemDetail> validation(
      List<Violation> errors, HttpServletRequest request) {
    return problem(
        HttpStatus.UNPROCESSABLE_CONTENT,
        "PACK_VALIDATION_ERROR",
        "Vui lòng kiểm tra các trường của gói câu hỏi.",
        errors,
        request);
  }

  @ExceptionHandler({
    HttpMessageNotReadableException.class,
    MissingServletRequestParameterException.class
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
    if ("CATALOG_PACK_NOT_FOUND".equals(code))
      problem.setInstance(URI.create("urn:teachmate:marketplace:pack-not-found"));
    problem.setProperty("code", code);
    problem.setProperty("correlationId", request.getAttribute(CorrelationIdFilter.ATTRIBUTE));
    if (!errors.isEmpty()) problem.setProperty("errors", errors);
    return ResponseEntity.status(status).body(problem);
  }
}
