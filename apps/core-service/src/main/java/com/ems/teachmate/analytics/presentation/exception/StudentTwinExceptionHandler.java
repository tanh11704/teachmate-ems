package com.ems.teachmate.analytics.presentation.exception;

import com.ems.teachmate.analytics.domain.exception.StudentTwinError;
import com.ems.teachmate.analytics.domain.exception.StudentTwinException;
import com.ems.teachmate.analytics.presentation.controller.StudentTwinController;
import com.ems.teachmate.classroom.domain.exception.ClassroomAccessDeniedException;
import com.ems.teachmate.classroom.domain.exception.ClassroomNotFoundException;
import com.ems.teachmate.classroom.domain.exception.TeacherWorkspaceAccessDeniedException;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(assignableTypes = StudentTwinController.class)
class StudentTwinExceptionHandler {
  @ExceptionHandler(StudentTwinException.class)
  ProblemDetail twin(StudentTwinException failure, HttpServletResponse response) {
    return domainProblem(failure.error(), response);
  }

  @ExceptionHandler(ClassroomNotFoundException.class)
  ProblemDetail missingClassroom(HttpServletResponse response) {
    return domainProblem(StudentTwinError.STUDENT_TWIN_NOT_FOUND, response);
  }

  @ExceptionHandler({
    ClassroomAccessDeniedException.class,
    TeacherWorkspaceAccessDeniedException.class
  })
  ProblemDetail classroomDenied(HttpServletResponse response) {
    return domainProblem(StudentTwinError.STUDENT_TWIN_ACCESS_DENIED, response);
  }

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  ProblemDetail malformed(HttpServletResponse response) {
    return problem(
        HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Dữ liệu không đúng định dạng.", response);
  }

  private static ProblemDetail domainProblem(StudentTwinError error, HttpServletResponse response) {
    HttpStatus status =
        error == StudentTwinError.STUDENT_TWIN_NOT_FOUND
            ? HttpStatus.NOT_FOUND
            : HttpStatus.FORBIDDEN;
    return problem(status, error.name(), StudentTwinMessages.of(error), response);
  }

  private static ProblemDetail problem(
      HttpStatus status, String code, String message, HttpServletResponse response) {
    ProblemDetail detail = ProblemDetail.forStatusAndDetail(status, message);
    detail.setTitle("Không thể đọc hồ sơ tiến triển");
    detail.setType(
        URI.create("https://teachmate.example/problems/" + code.toLowerCase(Locale.ROOT)));
    detail.setProperty("code", code);
    detail.setProperty("correlationId", response.getHeader("X-Correlation-ID"));
    return detail;
  }
}
