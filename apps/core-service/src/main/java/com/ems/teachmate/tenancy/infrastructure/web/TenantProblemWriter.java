package com.ems.teachmate.tenancy.infrastructure.web;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public class TenantProblemWriter {
  private final ObjectMapper json;

  void missing(HttpServletResponse response) throws IOException {
    write(
        response,
        HttpStatus.BAD_REQUEST,
        "TENANT_CONTEXT_REQUIRED",
        "Thiếu không gian làm việc",
        "Yêu cầu phải có X-Tenant-Id hợp lệ.");
  }

  void denied(HttpServletResponse response) throws IOException {
    write(
        response,
        HttpStatus.FORBIDDEN,
        "CROSS_TENANT_ACCESS_DENIED",
        "Không có quyền truy cập không gian",
        "Tài khoản không thuộc không gian làm việc được yêu cầu.");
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
