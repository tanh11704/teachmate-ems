package com.ems.teachmate.curriculum.presentation.exception;

import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.curriculum.presentation.controller.SubjectController;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(basePackageClasses = SubjectController.class)
class CurriculumExceptionHandler {
  @ExceptionHandler(InvalidCurriculumDataException.class)
  ResponseEntity<ProblemDetail> invalidData(
      InvalidCurriculumDataException exception, HttpServletResponse response) {
    String code = exception.errorCode().code();
    ResponseEntity<ProblemDetail> result =
        problem(
            HttpStatus.UNPROCESSABLE_CONTENT,
            code,
            "Dữ liệu khung chương trình không hợp lệ",
            exception.getMessage(),
            response);
    result
        .getBody()
        .setProperty(
            "errors", List.of(new FieldViolation(exception.field(), code, exception.getMessage())));
    return result;
  }

  @ExceptionHandler(CurriculumConflictException.class)
  ResponseEntity<ProblemDetail> conflict(
      CurriculumConflictException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.CONFLICT,
        exception.errorCode().code(),
        "Xung đột dữ liệu khung chương trình",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(CurriculumNotFoundException.class)
  ResponseEntity<ProblemDetail> notFound(
      CurriculumNotFoundException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.NOT_FOUND,
        "CURRICULUM_NOT_FOUND",
        "Không tìm thấy khung chương trình",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(CurriculumAccessDeniedException.class)
  ResponseEntity<ProblemDetail> accessDenied(
      CurriculumAccessDeniedException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.FORBIDDEN,
        "CURRICULUM_ACCESS_DENIED",
        "Không có quyền quản lý khung chương trình",
        exception.getMessage(),
        response);
  }

  private ResponseEntity<ProblemDetail> problem(
      HttpStatus status, String code, String title, String message, HttpServletResponse response) {
    ProblemDetail detail = ProblemDetail.forStatusAndDetail(status, message);
    detail.setType(
        URI.create("https://teachmate.example/problems/" + code.toLowerCase(Locale.ROOT)));
    detail.setTitle(title);
    detail.setProperty("code", code);
    detail.setProperty("correlationId", response.getHeader("X-Correlation-ID"));
    return ResponseEntity.status(status).body(detail);
  }

  private record FieldViolation(String field, String code, String message) {}
}
