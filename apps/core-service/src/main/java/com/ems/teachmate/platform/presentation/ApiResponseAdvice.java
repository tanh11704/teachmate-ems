package com.ems.teachmate.platform.presentation;

import com.ems.teachmate.observability.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.Instant;
import org.springframework.core.MethodParameter;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

@RestControllerAdvice(basePackages = "com.ems.teachmate")
public class ApiResponseAdvice implements ResponseBodyAdvice<Object> {
  private final HttpServletRequest request;
  private final HttpServletResponse response;
  private final Clock clock;

  public ApiResponseAdvice(HttpServletRequest request, HttpServletResponse response) {
    this.request = request;
    this.response = response;
    this.clock = Clock.systemUTC();
  }

  @Override
  public boolean supports(
      MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
    return true;
  }

  @Override
  public Object beforeBodyWrite(
      Object body,
      MethodParameter returnType,
      MediaType selectedContentType,
      Class<? extends HttpMessageConverter<?>> selectedConverterType,
      ServerHttpRequest serverRequest,
      ServerHttpResponse serverResponse) {
    if (body == null
        || body instanceof ApiResponse<?>
        || body instanceof ProblemDetail
        || body instanceof Resource) return body;

    HttpStatus status = HttpStatus.resolve(response.getStatus());
    if (status == null) status = HttpStatus.OK;
    boolean created = status == HttpStatus.CREATED;
    String code = created ? "RESOURCE_CREATED" : "REQUEST_SUCCEEDED";
    String message = created ? "Tạo dữ liệu thành công." : "Yêu cầu đã được xử lý thành công.";
    return new ApiResponse<>(
        true,
        code,
        message,
        body,
        new ApiResponse.Meta(
            Instant.now(clock), (String) request.getAttribute(CorrelationIdFilter.ATTRIBUTE)));
  }
}
