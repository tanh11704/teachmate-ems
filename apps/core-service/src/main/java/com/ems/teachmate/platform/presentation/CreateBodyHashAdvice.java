package com.ems.teachmate.platform.presentation;

import com.ems.teachmate.platform.application.service.RequestHash;
import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

/**
 * Hash the actual JSON body, including unknown/ignored fields, without retaining it in the receipt.
 */
@RestControllerAdvice
public class CreateBodyHashAdvice extends RequestBodyAdviceAdapter {
  static final String ATTRIBUTE = CreateBodyHashAdvice.class.getName();
  private final HttpServletRequest request;

  public CreateBodyHashAdvice(HttpServletRequest request) {
    this.request = request;
  }

  @Override
  public boolean supports(
      MethodParameter parameter, Type type, Class<? extends HttpMessageConverter<?>> converter) {
    return parameter.getMethod() != null
        && parameter.getMethod().getReturnType() == ApiResponse.class
        && "POST".equals(request.getMethod())
        && request.getHeader("Idempotency-Key") != null;
  }

  @Override
  public HttpInputMessage beforeBodyRead(
      HttpInputMessage message,
      MethodParameter parameter,
      Type type,
      Class<? extends HttpMessageConverter<?>> converter)
      throws IOException {
    byte[] body = message.getBody().readAllBytes();
    request.setAttribute(ATTRIBUTE, RequestHash.sha256(body));
    return new HttpInputMessage() {
      @Override
      public InputStream getBody() {
        return new ByteArrayInputStream(body);
      }

      @Override
      public HttpHeaders getHeaders() {
        return message.getHeaders();
      }
    };
  }
}
