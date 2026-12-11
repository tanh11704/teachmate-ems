package com.ems.teachmate.platform.presentation;

import com.ems.teachmate.observability.CorrelationIdFilter;
import com.ems.teachmate.platform.application.service.IdempotencyException;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.Locale;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class IdempotencyExceptionHandler {
  @ExceptionHandler(IdempotencyException.class)
  ResponseEntity<ProblemDetail> handle(IdempotencyException e, HttpServletRequest request) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.valueOf(e.reused() ? 409 : 400), e.getMessage());
    String code = e.reused() ? "IDEMPOTENCY_KEY_REUSED" : "INVALID_REQUEST";
    problem.setType(
        URI.create("https://teachmate.example/problems/" + code.toLowerCase(Locale.ROOT)));
    problem.setTitle("Yêu cầu không hợp lệ");
    problem.setProperty("code", code);
    problem.setProperty("correlationId", request.getAttribute(CorrelationIdFilter.ATTRIBUTE));
    return ResponseEntity.status(problem.getStatus()).body(problem);
  }
}
