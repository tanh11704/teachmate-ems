package com.ems.teachmate.classroom.presentation.exception;

import com.ems.teachmate.classroom.domain.exception.TeacherWorkspaceAccessDeniedException;
import com.ems.teachmate.classroom.presentation.controller.ClassroomController;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = ClassroomController.class)
class ClassroomExceptionHandler {
  @ExceptionHandler(TeacherWorkspaceAccessDeniedException.class)
  ResponseEntity<ProblemDetail> accessDenied(
      TeacherWorkspaceAccessDeniedException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.FORBIDDEN,
        "TEACHER_WORKSPACE_ACCESS_DENIED",
        "Không có quyền quản lý lớp học",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ProblemDetail> validation(
      MethodArgumentNotValidException exception, HttpServletResponse response) {
    var result =
        problem(
            HttpStatus.UNPROCESSABLE_CONTENT,
            "VALIDATION_ERROR",
            "Dữ liệu lớp học không hợp lệ",
            "Vui lòng nhập tên lớp, môn học và kiểm tra độ dài dữ liệu.",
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
                            "INVALID_VALUE",
                            "Giá trị không hợp lệ."))
                .toList());
    return result;
  }

  private ResponseEntity<ProblemDetail> problem(
      HttpStatus status, String code, String title, String message, HttpServletResponse response) {
    var detail = ProblemDetail.forStatusAndDetail(status, message);
    detail.setType(URI.create("https://teachmate.example/problems/" + code.toLowerCase()));
    detail.setTitle(title);
    detail.setProperty("code", code);
    detail.setProperty("correlationId", response.getHeader("X-Correlation-ID"));
    return ResponseEntity.status(status).body(detail);
  }

  private record FieldViolation(String field, String code, String message) {}
}
