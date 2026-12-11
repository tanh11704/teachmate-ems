package com.ems.teachmate.questionbank.presentation.exception;

import com.ems.teachmate.questionbank.domain.exception.InvalidQuestionAnswerException;
import com.ems.teachmate.questionbank.domain.exception.InvalidQuestionConceptSelectionException;
import com.ems.teachmate.questionbank.domain.exception.InvalidQuestionConceptsException;
import com.ems.teachmate.questionbank.domain.exception.InvalidQuestionTransitionException;
import com.ems.teachmate.questionbank.domain.exception.PlatformVisibilityForbiddenException;
import com.ems.teachmate.questionbank.domain.exception.PublishedQuestionDeletionException;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.questionbank.domain.exception.QuestionHandoverException;
import com.ems.teachmate.questionbank.domain.exception.QuestionHasAttemptHistoryException;
import com.ems.teachmate.questionbank.domain.exception.QuestionImportConflictException;
import com.ems.teachmate.questionbank.domain.exception.QuestionImportException;
import com.ems.teachmate.questionbank.domain.exception.QuestionLifecycleConflictException;
import com.ems.teachmate.questionbank.domain.exception.QuestionMetadataIncompleteException;
import com.ems.teachmate.questionbank.domain.exception.QuestionNotFoundException;
import com.ems.teachmate.questionbank.domain.exception.QuestionNotReadyException;
import com.ems.teachmate.questionbank.domain.exception.QuestionVersionConflictException;
import com.ems.teachmate.questionbank.domain.exception.UnsupportedQuestionVisibilityException;
import com.ems.teachmate.questionbank.presentation.controller.ConceptSuggestionController;
import com.ems.teachmate.questionbank.presentation.controller.QuestionImportController;
import com.ems.teachmate.questionbank.presentation.controller.QuestionMetadataController;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.util.List;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

@RestControllerAdvice(
    assignableTypes = {
      QuestionMetadataController.class,
      QuestionImportController.class,
      ConceptSuggestionController.class
    })
@Order(Ordered.HIGHEST_PRECEDENCE)
class QuestionExceptionHandler {
  @ExceptionHandler(
      com.ems.teachmate.questionbank.domain.exception.QuestionImportSourceGoneException.class)
  ResponseEntity<ProblemDetail> sourceGone(
      com.ems.teachmate.questionbank.domain.exception.QuestionImportSourceGoneException exception,
      HttpServletResponse response) {
    return problem(
        HttpStatus.GONE,
        "QUESTION_IMPORT_SOURCE_PURGED",
        "Tệp đã hết hạn",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(QuestionImportConflictException.class)
  ResponseEntity<ProblemDetail> importConflict(
      QuestionImportConflictException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.CONFLICT,
        "QUESTION_IMPORT_CONFLICT",
        "Yêu cầu nhập bị xung đột",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(QuestionImportException.class)
  ResponseEntity<ProblemDetail> invalidImport(
      QuestionImportException exception, HttpServletResponse response) {
    ResponseEntity<ProblemDetail> result =
        problem(
            exception.code().equals("UNSUPPORTED_FORMAT")
                ? HttpStatus.UNSUPPORTED_MEDIA_TYPE
                : exception.code().equals("IMPORT_QUOTA_EXCEEDED")
                    ? HttpStatus.TOO_MANY_REQUESTS
                    : HttpStatus.UNPROCESSABLE_CONTENT,
            exception.code(),
            "Không thể duyệt bản trích xuất",
            exception.getMessage(),
            response);
    String field =
        exception.code().equals("QUESTION_IMPORT_SUBJECT_UNAVAILABLE") ? "/subjectId" : "/import";
    result
        .getBody()
        .setProperty(
            "errors", List.of(new FieldViolation(field, "INVALID_VALUE", exception.getMessage())));
    return result;
  }

  @ExceptionHandler(InvalidQuestionTransitionException.class)
  ResponseEntity<ProblemDetail> invalidTransition(
      InvalidQuestionTransitionException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.CONFLICT,
        "QUESTION_LIFECYCLE_TRANSITION_INVALID",
        "Không thể chuyển trạng thái câu hỏi",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(QuestionLifecycleConflictException.class)
  ResponseEntity<ProblemDetail> lifecycleConflict(
      QuestionLifecycleConflictException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.CONFLICT,
        "QUESTION_LIFECYCLE_CONFLICT",
        "Trạng thái hiện tại không cho phép thao tác này",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(PlatformVisibilityForbiddenException.class)
  ResponseEntity<ProblemDetail> platformForbidden(
      PlatformVisibilityForbiddenException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.FORBIDDEN,
        "PLATFORM_VISIBILITY_FORBIDDEN",
        "Chỉ quản trị nội dung nền tảng mới được đặt phạm vi Nền tảng",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(QuestionMetadataIncompleteException.class)
  ResponseEntity<ProblemDetail> incomplete(
      QuestionMetadataIncompleteException exception, HttpServletResponse response) {
    ResponseEntity<ProblemDetail> result =
        problem(
            HttpStatus.UNPROCESSABLE_CONTENT,
            "QUESTION_METADATA_INCOMPLETE",
            "Câu hỏi chưa đủ metadata tối thiểu",
            exception.getMessage(),
            response);
    result
        .getBody()
        .setProperty(
            "errors",
            exception.missingFields().stream()
                .map(
                    field ->
                        new FieldViolation(
                            field,
                            "REQUIRED",
                            field.equals("/subject")
                                ? "Chọn môn học trước khi chuyển trạng thái."
                                : "Gắn ít nhất một khái niệm trước khi chuyển trạng thái."))
                .toList());
    return result;
  }

  @ExceptionHandler(InvalidQuestionConceptSelectionException.class)
  ResponseEntity<ProblemDetail> conceptSelection(
      InvalidQuestionConceptSelectionException exception, HttpServletResponse response) {
    ResponseEntity<ProblemDetail> result = invalidConcepts(exception, response);
    result
        .getBody()
        .setProperty(
            "errors",
            exception.fields().stream()
                .map(
                    field ->
                        new FieldViolation(
                            field, "INVALID_VALUE", "Concept không tồn tại hoặc không chọn được."))
                .toList());
    return result;
  }

  @ExceptionHandler(InvalidQuestionConceptsException.class)
  ResponseEntity<ProblemDetail> invalidConcepts(
      RuntimeException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.UNPROCESSABLE_CONTENT,
        "QUESTION_CONCEPT_INVALID",
        "Concept gắn cho câu hỏi không hợp lệ",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ResponseEntity<ProblemDetail> unreadable(
      HttpMessageNotReadableException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.BAD_REQUEST,
        "INVALID_REQUEST",
        "Dữ liệu không hợp lệ",
        "Vui lòng kiểm tra dữ liệu đã gửi.",
        response);
  }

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

  @ExceptionHandler(QuestionHandoverException.class)
  ResponseEntity<ProblemDetail> handoverRejected(
      QuestionHandoverException exception, HttpServletResponse response) {
    String field =
        switch (exception.rejection()) {
          case HANDOVER_TARGET_INVALID -> "/newAuthorAccountId";
          case HANDOVER_REASON_INVALID -> "/reason";
          case QUESTION_AUTHOR_STILL_ACTIVE, QUESTION_HANDOVER_REQUIRED -> null;
        };
    ResponseEntity<ProblemDetail> result =
        problem(
            field == null ? HttpStatus.CONFLICT : HttpStatus.UNPROCESSABLE_CONTENT,
            exception.rejection().name(),
            "Không thể xử lý câu hỏi của tác giả đã rời tổ chức",
            exception.getMessage(),
            response);
    if (field != null)
      result
          .getBody()
          .setProperty(
              "errors",
              List.of(
                  new FieldViolation(field, exception.rejection().name(), exception.getMessage())));
    return result;
  }

  @ExceptionHandler(QuestionHasAttemptHistoryException.class)
  ResponseEntity<ProblemDetail> attemptHistoryDeletion(
      QuestionHasAttemptHistoryException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.CONFLICT,
        "QUESTION_HAS_ATTEMPT_HISTORY",
        "Không thể xoá lịch sử bài làm",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(PublishedQuestionDeletionException.class)
  ResponseEntity<ProblemDetail> publishedDeletion(
      PublishedQuestionDeletionException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.CONFLICT,
        "QUESTION_ALREADY_PUBLISHED",
        "Không thể xoá câu hỏi đã phát hành",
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

  @ExceptionHandler(HandlerMethodValidationException.class)
  ResponseEntity<ProblemDetail> parameterValidation(
      HandlerMethodValidationException exception, HttpServletResponse response) {
    ResponseEntity<ProblemDetail> result =
        problem(
            HttpStatus.UNPROCESSABLE_CONTENT,
            "VALIDATION_ERROR",
            "Tham số không hợp lệ",
            "Vui lòng kiểm tra lại tham số đã gửi.",
            response);
    result
        .getBody()
        .setProperty(
            "errors",
            exception.getParameterValidationResults().stream()
                .map(
                    error ->
                        new FieldViolation(
                            "/" + error.getMethodParameter().getParameterName(),
                            "INVALID_VALUE",
                            "Giá trị không hợp lệ."))
                .toList());
    return result;
  }

  @ExceptionHandler(MissingServletRequestParameterException.class)
  ResponseEntity<ProblemDetail> missingParameter(
      MissingServletRequestParameterException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.BAD_REQUEST,
        "INVALID_REQUEST",
        "Thiếu tham số bắt buộc",
        "Vui lòng gửi đầy đủ tham số bắt buộc.",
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
