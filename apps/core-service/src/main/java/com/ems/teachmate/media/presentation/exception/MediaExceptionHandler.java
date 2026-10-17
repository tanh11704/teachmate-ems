package com.ems.teachmate.media.presentation.exception;

import com.ems.teachmate.media.domain.exception.MediaAccessDeniedException;
import com.ems.teachmate.media.domain.exception.MediaNotFoundException;
import com.ems.teachmate.media.domain.exception.MediaStorageException;
import com.ems.teachmate.media.presentation.controller.ProfileMediaController;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = ProfileMediaController.class)
class MediaExceptionHandler {
  @ExceptionHandler(MediaNotFoundException.class)
  ResponseEntity<ProblemDetail> notFound(
      MediaNotFoundException exception, HttpServletResponse response) {
    return problem(HttpStatus.NOT_FOUND, "MEDIA_NOT_FOUND", exception.getMessage(), response);
  }

  @ExceptionHandler(MediaAccessDeniedException.class)
  ResponseEntity<ProblemDetail> denied(
      MediaAccessDeniedException exception, HttpServletResponse response) {
    return problem(HttpStatus.FORBIDDEN, "MEDIA_ACCESS_DENIED", exception.getMessage(), response);
  }

  @ExceptionHandler(MediaStorageException.class)
  ResponseEntity<ProblemDetail> storage(
      MediaStorageException exception, HttpServletResponse response) {
    return problem(
        HttpStatus.SERVICE_UNAVAILABLE,
        "MEDIA_STORAGE_UNAVAILABLE",
        "Kho hình ảnh tạm thời không khả dụng. Vui lòng thử lại sau.",
        response);
  }

  private ResponseEntity<ProblemDetail> problem(
      HttpStatus status, String code, String message, HttpServletResponse response) {
    ProblemDetail detail = ProblemDetail.forStatusAndDetail(status, message);
    detail.setType(URI.create("https://teachmate.example/problems/" + code.toLowerCase()));
    detail.setTitle("Không thể xử lý hình ảnh");
    detail.setProperty("code", code);
    detail.setProperty("correlationId", response.getHeader("X-Correlation-ID"));
    return ResponseEntity.status(status).body(detail);
  }
}
