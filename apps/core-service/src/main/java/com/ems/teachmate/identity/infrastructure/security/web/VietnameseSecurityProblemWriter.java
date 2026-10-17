package com.ems.teachmate.identity.infrastructure.security.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public class VietnameseSecurityProblemWriter
    implements AuthenticationEntryPoint, AccessDeniedHandler {
  private final ObjectMapper json;

  @Override
  public void commence(
      HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
      throws IOException {
    write(
        response,
        HttpStatus.UNAUTHORIZED,
        "UNAUTHENTICATED",
        "Chưa xác thực",
        "Bạn cần đăng nhập bằng access token hợp lệ để truy cập tài nguyên này.");
  }

  @Override
  public void handle(
      HttpServletRequest request, HttpServletResponse response, AccessDeniedException exception)
      throws IOException {
    write(
        response,
        HttpStatus.FORBIDDEN,
        "ACCESS_DENIED",
        "Không có quyền truy cập",
        "Tài khoản hiện tại không có quyền thực hiện thao tác này.");
  }

  private void write(
      HttpServletResponse response, HttpStatus status, String code, String title, String message)
      throws IOException {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, message);
    problem.setType(URI.create("https://teachmate.example/problems/" + code.toLowerCase()));
    problem.setTitle(title);
    problem.setProperty("code", code);
    problem.setProperty("correlationId", response.getHeader("X-Correlation-ID"));
    response.setStatus(status.value());
    response.setCharacterEncoding("UTF-8");
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    json.writeValue(response.getOutputStream(), problem);
  }
}
