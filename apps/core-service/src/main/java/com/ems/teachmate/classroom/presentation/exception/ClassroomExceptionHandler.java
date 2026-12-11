package com.ems.teachmate.classroom.presentation.exception;

import com.ems.teachmate.classroom.domain.exception.ArchivedClassroomModificationException;
import com.ems.teachmate.classroom.domain.exception.ClassroomAccessDeniedException;
import com.ems.teachmate.classroom.domain.exception.ClassroomCollaboratorNotFoundException;
import com.ems.teachmate.classroom.domain.exception.ClassroomCollaboratorRejectedException;
import com.ems.teachmate.classroom.domain.exception.ClassroomInvitationRejectedException;
import com.ems.teachmate.classroom.domain.exception.ClassroomNotFoundException;
import com.ems.teachmate.classroom.domain.exception.EnrollmentRejectedException;
import com.ems.teachmate.classroom.domain.exception.InvalidAcademicYearException;
import com.ems.teachmate.classroom.domain.exception.JoinCodeGenerationException;
import com.ems.teachmate.classroom.domain.exception.RosterImportRejectedException;
import com.ems.teachmate.classroom.domain.exception.TeacherWorkspaceAccessDeniedException;
import com.ems.teachmate.classroom.presentation.controller.ClassroomCollaboratorController;
import com.ems.teachmate.classroom.presentation.controller.ClassroomController;
import com.ems.teachmate.classroom.presentation.controller.ClassroomInvitationController;
import com.ems.teachmate.classroom.presentation.controller.EnrollmentController;
import com.ems.teachmate.classroom.presentation.controller.EnrollmentControlsController;
import com.ems.teachmate.classroom.presentation.controller.RosterImportController;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.util.List;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

@RestControllerAdvice(
    assignableTypes = {
      com.ems.teachmate.classroom.presentation.controller.StudentGroupController.class,
      ClassroomController.class,
      ClassroomCollaboratorController.class,
      EnrollmentController.class,
      EnrollmentControlsController.class,
      RosterImportController.class,
      ClassroomInvitationController.class
    })
class ClassroomExceptionHandler {
  @ExceptionHandler(
      com.ems.teachmate.classroom.domain.exception.StudentGroupRejectedException.class)
  ResponseEntity<ProblemDetail> groupRejected(
      com.ems.teachmate.classroom.domain.exception.StudentGroupRejectedException exception,
      HttpServletResponse response) {
    HttpStatus status =
        exception.reason()
                == com.ems.teachmate.classroom.domain.exception.StudentGroupRejection.NAME_TAKEN
            ? HttpStatus.CONFLICT
            : HttpStatus.UNPROCESSABLE_CONTENT;
    ResponseEntity<ProblemDetail> result =
        problem(
            status, exception.code(), "Không thể cập nhật nhóm", exception.getMessage(), response);
    result
        .getBody()
        .setProperty(
            "errors",
            List.of(
                new FieldViolation(exception.field(), exception.code(), exception.getMessage())));
    return result;
  }

  @ExceptionHandler(
      com.ems.teachmate.classroom.domain.exception.StudentGroupNotFoundException.class)
  ResponseEntity<ProblemDetail> groupNotFound(
      com.ems.teachmate.classroom.domain.exception.StudentGroupNotFoundException exception,
      HttpServletResponse response) {
    return problem(
        HttpStatus.NOT_FOUND,
        "STUDENT_GROUP_NOT_FOUND",
        "Không tìm thấy nhóm học sinh",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler({PessimisticLockingFailureException.class, QueryTimeoutException.class})
  ResponseEntity<ProblemDetail> joinBusy(Exception exception, HttpServletResponse response) {
    return problem(
        HttpStatus.CONFLICT,
        "CLASSROOM_JOIN_BUSY",
        "Lớp học đang bận",
        "Lớp học đang xử lý yêu cầu khác. Vui lòng thử tham gia lại sau ít giây.",
        response);
  }

  @ExceptionHandler(ClassroomCollaboratorNotFoundException.class)
  ResponseEntity<ProblemDetail> collaboratorNotFound(
      ClassroomCollaboratorNotFoundException ex, HttpServletResponse response) {
    return problem(
        HttpStatus.NOT_FOUND,
        "CLASSROOM_COLLABORATOR_NOT_FOUND",
        "Không tìm thấy lời mời",
        ex.getMessage(),
        response);
  }

  @ExceptionHandler(ClassroomCollaboratorRejectedException.class)
  ResponseEntity<ProblemDetail> collaboratorRejected(
      ClassroomCollaboratorRejectedException ex, HttpServletResponse response) {
    boolean validation =
        ex.code().equals("CLASSROOM_COLLABORATOR_NOT_ELIGIBLE")
            || ex.code().equals("CLASSROOM_COLLABORATOR_INVALID_TARGET")
            || ex.code().equals("VALIDATION_ERROR");
    ResponseEntity<ProblemDetail> result =
        problem(
            validation ? HttpStatus.UNPROCESSABLE_CONTENT : HttpStatus.CONFLICT,
            ex.code(),
            "Không thể xử lý cộng tác",
            ex.getMessage(),
            response);
    if (validation)
      result
          .getBody()
          .setProperty(
              "errors", List.of(new FieldViolation(ex.field(), ex.code(), ex.getMessage())));
    return result;
  }

  @ExceptionHandler(EnrollmentRejectedException.class)
  ResponseEntity<ProblemDetail> enrollmentRejected(
      EnrollmentRejectedException exception, HttpServletResponse response) {
    HttpStatus status =
        switch (exception.reason()) {
          case STUDENT_REQUIRED, STUDENT_SUSPENDED -> HttpStatus.FORBIDDEN;
          case INVALID_CODE -> HttpStatus.NOT_FOUND;
          case CLASSROOM_ARCHIVED, CLASSROOM_FULL, ENROLLMENT_INACTIVE, CAPACITY_TOO_SMALL ->
              HttpStatus.CONFLICT;
        };
    return problem(
        status, exception.code(), "Không thể tham gia lớp", exception.getMessage(), response);
  }

  @ExceptionHandler(RosterImportRejectedException.class)
  ResponseEntity<ProblemDetail> importRejected(
      RosterImportRejectedException exception, HttpServletResponse response) {
    ResponseEntity<ProblemDetail> result =
        problem(
            HttpStatus.UNPROCESSABLE_CONTENT,
            exception.code(),
            "Không thể nhập danh sách",
            exception.getMessage(),
            response);
    result
        .getBody()
        .setProperty(
            "errors",
            List.of(
                new FieldViolation(exception.field(), exception.code(), exception.getMessage())));
    return result;
  }

  @ExceptionHandler(ClassroomInvitationRejectedException.class)
  ResponseEntity<ProblemDetail> invitationRejected(
      ClassroomInvitationRejectedException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.CONFLICT,
        exception.code(),
        "Không thể chấp nhận lời mời",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(InvalidAcademicYearException.class)
  ResponseEntity<ProblemDetail> invalidAcademicYear(
      InvalidAcademicYearException exception, HttpServletResponse response) {
    ResponseEntity<ProblemDetail> result =
        problem(
            HttpStatus.UNPROCESSABLE_CONTENT,
            "CLASSROOM_ACADEMIC_YEAR_INVALID",
            "Năm học không hợp lệ",
            exception.getMessage(),
            response);
    result
        .getBody()
        .setProperty(
            "errors",
            List.of(
                new FieldViolation(
                    "/academicYear", "CLASSROOM_ACADEMIC_YEAR_INVALID", exception.getMessage())));
    return result;
  }

  @ExceptionHandler(ArchivedClassroomModificationException.class)
  ResponseEntity<ProblemDetail> archivedModification(
      ArchivedClassroomModificationException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.CONFLICT,
        "CLASSROOM_ARCHIVED",
        "Lớp học đã được lưu trữ",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(JoinCodeGenerationException.class)
  ResponseEntity<ProblemDetail> joinCodeGeneration(
      JoinCodeGenerationException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.SERVICE_UNAVAILABLE,
        "CLASSROOM_JOIN_CODE_EXHAUSTED",
        "Không thể tạo mã lớp học",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(ClassroomNotFoundException.class)
  ResponseEntity<ProblemDetail> notFound(
      ClassroomNotFoundException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.NOT_FOUND,
        "CLASSROOM_NOT_FOUND",
        "Không tìm thấy lớp học",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(ClassroomAccessDeniedException.class)
  ResponseEntity<ProblemDetail> accessDenied(
      ClassroomAccessDeniedException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.FORBIDDEN,
        "CLASSROOM_ACCESS_DENIED",
        "Không có quyền quản lý lớp học",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(TeacherWorkspaceAccessDeniedException.class)
  ResponseEntity<ProblemDetail> workspaceRoleDenied(
      TeacherWorkspaceAccessDeniedException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.FORBIDDEN,
        "TEACHER_WORKSPACE_ACCESS_DENIED",
        "Không có vai trò quản lý lớp học",
        exception.getMessage(),
        response);
  }

  @ExceptionHandler(HandlerMethodValidationException.class)
  ResponseEntity<ProblemDetail> queryValidation(
      HandlerMethodValidationException exception, HttpServletResponse response) {
    ResponseEntity<ProblemDetail> result =
        problem(
            HttpStatus.UNPROCESSABLE_CONTENT,
            "VALIDATION_ERROR",
            "Dữ liệu lớp học không hợp lệ",
            "Vui lòng kiểm tra số trang và kích thước trang.",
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

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ProblemDetail> validation(
      MethodArgumentNotValidException exception, HttpServletResponse response) {
    ResponseEntity<ProblemDetail> result =
        problem(
            HttpStatus.UNPROCESSABLE_CONTENT,
            "VALIDATION_ERROR",
            "Dữ liệu lớp học không hợp lệ",
            "Vui lòng kiểm tra thông tin lớp học và mã tham gia.",
            response);
    result
        .getBody()
        .setProperty(
            "errors",
            exception.getBindingResult().getFieldErrors().stream()
                .map(
                    error ->
                        new FieldViolation(
                            "/"
                                + error
                                    .getField()
                                    .replaceAll("\\[(\\d+)\\]", "/$1")
                                    .replace('.', '/'),
                            "INVALID_VALUE",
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

  private record FieldViolation(String field, String code, String message) {}
}
