package com.ems.teachmate.observability;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

public class CorrelationIdFilter extends OncePerRequestFilter {

  public static final String HEADER = "X-Correlation-ID";
  public static final String ATTRIBUTE = "correlationId";
  private static final int MAX_CLIENT_PREFIX_LENGTH = 91;
  private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9._-]{1,128}");

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String incoming = request.getHeader(HEADER);
    String requestId = UUID.randomUUID().toString();
    String correlationId =
        incoming != null && SAFE_ID.matcher(incoming).matches()
            ? incoming.substring(0, Math.min(incoming.length(), MAX_CLIENT_PREFIX_LENGTH))
                + "."
                + requestId
            : requestId;
    request.setAttribute(ATTRIBUTE, correlationId);
    response.setHeader(HEADER, correlationId);
    try (MDC.MDCCloseable ignored = MDC.putCloseable(ATTRIBUTE, correlationId)) {
      chain.doFilter(request, response);
    }
  }
}
