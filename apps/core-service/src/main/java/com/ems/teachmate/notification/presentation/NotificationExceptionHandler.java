package com.ems.teachmate.notification.presentation;

import com.ems.teachmate.notification.application.exception.NotificationRejectedException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@org.springframework.core.annotation.Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(
    assignableTypes = {
      NotificationController.class,
      NotificationPreferenceController.class,
      ModerationInboxController.class
    })
public class NotificationExceptionHandler {
  @ExceptionHandler(NotificationRejectedException.class)
  ProblemDetail rejected(
      NotificationRejectedException exception, jakarta.servlet.http.HttpServletRequest request) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatusCode.valueOf(exception.forbidden() ? 403 : 404), exception.getMessage());
    problem.setTitle("Không thể xem thông báo");
    problem.setType(java.net.URI.create("https://teachmate.example/problems/notification-access"));
    problem.setProperty(
        "code", exception.forbidden() ? "NOTIFICATION_ACCESS_DENIED" : "NOTIFICATION_NOT_FOUND");
    problem.setProperty(
        "correlationId",
        request.getAttribute(com.ems.teachmate.observability.CorrelationIdFilter.ATTRIBUTE));
    return problem;
  }

  @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
  ProblemDetail invalid(
      org.springframework.web.bind.MethodArgumentNotValidException exception,
      jakarta.servlet.http.HttpServletRequest request) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatusCode.valueOf(422), "Vui lòng kiểm tra dữ liệu đã gửi.");
    problem.setTitle("Dữ liệu không hợp lệ");
    problem.setType(java.net.URI.create("https://teachmate.example/problems/validation_error"));
    problem.setProperty("code", "VALIDATION_ERROR");
    problem.setProperty(
        "correlationId",
        request.getAttribute(com.ems.teachmate.observability.CorrelationIdFilter.ATTRIBUTE));
    problem.setProperty(
        "errors",
        exception.getBindingResult().getFieldErrors().stream()
            .map(
                error ->
                    java.util.Map.of(
                        "field",
                        "/" + error.getField(),
                        "code",
                        "REQUIRED",
                        "message",
                        "Vui lòng chọn bật hoặc tắt kênh thông báo."))
            .toList());
    return problem;
  }

  @ExceptionHandler(
      com.ems.teachmate.notification.application.exception.NotificationInvalidException.class)
  ProblemDetail invalidPage(
      com.ems.teachmate.notification.application.exception.NotificationInvalidException exception,
      jakarta.servlet.http.HttpServletRequest request) {
    return validation(
        java.util.List.of(
            java.util.Map.of(
                "field",
                "/" + exception.field(),
                "code",
                "INVALID_VALUE",
                "message",
                exception.getMessage())),
        request);
  }

  @ExceptionHandler(
      org.springframework.web.method.annotation.HandlerMethodValidationException.class)
  ProblemDetail invalidParameters(
      org.springframework.web.method.annotation.HandlerMethodValidationException exception,
      jakarta.servlet.http.HttpServletRequest request) {
    return validation(
        exception.getParameterValidationResults().stream()
            .map(
                result ->
                    java.util.Map.of(
                        "field",
                        "/" + result.getMethodParameter().getParameterName(),
                        "code",
                        "INVALID_VALUE",
                        "message",
                        "Giá trị không hợp lệ."))
            .toList(),
        request);
  }

  private ProblemDetail validation(
      java.util.List<java.util.Map<String, String>> errors,
      jakarta.servlet.http.HttpServletRequest request) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.UNPROCESSABLE_CONTENT, "Vui lòng kiểm tra dữ liệu đã gửi.");
    problem.setType(java.net.URI.create("https://teachmate.example/problems/validation_error"));
    problem.setProperty("code", "VALIDATION_ERROR");
    problem.setProperty(
        "correlationId",
        request.getAttribute(com.ems.teachmate.observability.CorrelationIdFilter.ATTRIBUTE));
    problem.setProperty("errors", errors);
    return problem;
  }

  @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
  ProblemDetail malformed(jakarta.servlet.http.HttpServletRequest request) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.BAD_REQUEST, "Dữ liệu yêu cầu không đúng định dạng.");
    problem.setType(java.net.URI.create("https://teachmate.example/problems/invalid_request"));
    problem.setProperty("code", "INVALID_REQUEST");
    problem.setProperty(
        "correlationId",
        request.getAttribute(com.ems.teachmate.observability.CorrelationIdFilter.ATTRIBUTE));
    return problem;
  }
}
