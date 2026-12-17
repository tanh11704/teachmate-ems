package com.ems.teachmate.consent.presentation.exception;

import com.ems.teachmate.consent.domain.exception.ConsentException;
import com.ems.teachmate.consent.presentation.controller.ConsentPolicyAdminController;
import com.ems.teachmate.consent.presentation.controller.GuardianConsentController;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(
    assignableTypes = {GuardianConsentController.class, ConsentPolicyAdminController.class})
class ConsentExceptionHandler {
  @ExceptionHandler(ConsentException.class)
  ProblemDetail consent(ConsentException e, HttpServletResponse response) {
    HttpStatus status =
        switch (e.error()) {
          case FORBIDDEN -> HttpStatus.FORBIDDEN;
          case CONSENT_NOT_FOUND -> HttpStatus.NOT_FOUND;
          case CONSENT_STATE_CONFLICT, IDEMPOTENCY_KEY_REUSED, CONSENT_POLICY_UNAVAILABLE ->
              HttpStatus.CONFLICT;
          case INVALID_REQUEST -> HttpStatus.BAD_REQUEST;
          case VALIDATION_ERROR -> HttpStatus.UNPROCESSABLE_CONTENT;
        };
    ProblemDetail detail = problem(status, e.error().name(), e.getMessage(), response);
    if (e.pointer() != null)
      detail.setProperty(
          "errors", List.of(new FieldViolation(e.pointer(), "INVALID_VALUE", e.getMessage())));
    return detail;
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ProblemDetail invalid(MethodArgumentNotValidException e, HttpServletResponse response) {
    ProblemDetail detail =
        problem(
            HttpStatus.UNPROCESSABLE_CONTENT,
            "VALIDATION_ERROR",
            "Vui lòng kiểm tra lại các trường thông tin.",
            response);
    detail.setProperty(
        "errors",
        e.getBindingResult().getFieldErrors().stream()
            .map(
                error ->
                    new FieldViolation(
                        "/" + error.getField().replaceAll("\\[(\\d+)]", "/$1").replace('.', '/'),
                        "INVALID_VALUE",
                        "Giá trị không hợp lệ."))
            .toList());
    return detail;
  }

  @ExceptionHandler({
    HttpMessageNotReadableException.class,
    MissingRequestHeaderException.class,
    MethodArgumentTypeMismatchException.class
  })
  ProblemDetail malformed(HttpServletResponse response) {
    return problem(
        HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Dữ liệu không đúng định dạng.", response);
  }

  private ProblemDetail problem(
      HttpStatus status, String code, String message, HttpServletResponse response) {
    ProblemDetail detail = ProblemDetail.forStatusAndDetail(status, message);
    detail.setTitle("Không thể xử lý yêu cầu đồng ý");
    detail.setType(
        URI.create("https://teachmate.example/problems/" + code.toLowerCase(Locale.ROOT)));
    detail.setProperty("code", code);
    detail.setProperty("correlationId", response.getHeader("X-Correlation-ID"));
    return detail;
  }

  record FieldViolation(String field, String code, String message) {}
}
