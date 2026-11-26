package com.ems.teachmate.classroom.presentation.exception;

import com.ems.teachmate.classroom.domain.exception.TeacherWorkspaceAccessDeniedException;
import com.ems.teachmate.classroom.domain.model.CollaboratorRole;
import com.ems.teachmate.classroom.presentation.controller.ClassroomCollaboratorController;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.util.List;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;
import tools.jackson.databind.exc.InvalidFormatException;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = ClassroomCollaboratorController.class)
class ClassroomCollaboratorValidationHandler {
  @ExceptionHandler(HttpMessageNotReadableException.class)
  ResponseEntity<ProblemDetail> unreadable(
      HttpMessageNotReadableException ex, HttpServletResponse response) {
    if (!(ex.getMostSpecificCause() instanceof InvalidFormatException format)
        || format.getTargetType() != CollaboratorRole.class)
      return problem(
          HttpStatus.BAD_REQUEST,
          "INVALID_REQUEST",
          "Dữ liệu không hợp lệ",
          "Vui lòng kiểm tra dữ liệu đã gửi.",
          response);
    ResponseEntity<ProblemDetail> result =
        problem(
            HttpStatus.UNPROCESSABLE_CONTENT,
            "VALIDATION_ERROR",
            "Dữ liệu không hợp lệ",
            "Vui lòng kiểm tra dữ liệu yêu cầu.",
            response);
    result
        .getBody()
        .setProperty(
            "errors",
            List.of(new FieldViolation("/role", "INVALID_VALUE", "Giá trị không hợp lệ.")));
    return result;
  }

  @ExceptionHandler(AccessDeniedException.class)
  ResponseEntity<ProblemDetail> responseDenied(
      AccessDeniedException exception, HttpServletRequest request, HttpServletResponse response) {
    // Method-security rejects suspended members before the application use case runs.
    // Keep the invitation-response error identical at both authorization boundaries.
    Object matched = request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE);
    boolean invitationResponse =
        matched instanceof HandlerMethod handler
            && (handler.getMethod().getName().equals("accept")
                || handler.getMethod().getName().equals("decline"));
    if (!invitationResponse)
      return problem(
          HttpStatus.FORBIDDEN,
          "ACCESS_DENIED",
          "Không có quyền truy cập",
          "Bạn không có quyền thực hiện thao tác này.",
          response);
    return problem(
        HttpStatus.FORBIDDEN,
        "TEACHER_WORKSPACE_ACCESS_DENIED",
        "Không có vai trò quản lý lớp học",
        new TeacherWorkspaceAccessDeniedException().getMessage(),
        response);
  }

  @ExceptionHandler({PessimisticLockingFailureException.class, QueryTimeoutException.class})
  ResponseEntity<ProblemDetail> collaboratorBusy(
      Exception exception, HttpServletResponse response) {
    return problem(
        HttpStatus.CONFLICT,
        "CLASSROOM_JOIN_BUSY",
        "Lớp học đang bận",
        "Lớp học đang xử lý thay đổi cộng tác viên hoặc thành viên. Vui lòng thử lại sau ít giây.",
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

  private record FieldViolation(String field, String code, String message) {}
}
