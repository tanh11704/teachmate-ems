package com.ems.teachmate.platform.security;

import com.ems.teachmate.observability.CorrelationIdFilter;
import com.ems.teachmate.platform.security.RateLimiter.Decision;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

public class RateLimitFilter extends OncePerRequestFilter {
  private final RateLimiter limiter;
  private final ObjectMapper json;
  private final String apiPrefix;
  private final int generalCapacity;
  private final int authCapacity;
  private final Duration window;

  public RateLimitFilter(
      RateLimiter limiter,
      ObjectMapper json,
      String apiPrefix,
      int generalCapacity,
      int authCapacity,
      Duration window) {
    this.limiter = limiter;
    this.json = json;
    this.apiPrefix = apiPrefix;
    this.generalCapacity = generalCapacity;
    this.authCapacity = authCapacity;
    this.window = window;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return "OPTIONS".equals(request.getMethod()) || !request.getRequestURI().startsWith(apiPrefix);
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    boolean authentication = request.getRequestURI().startsWith(apiPrefix + "/auth/");
    String group = authentication ? "auth" : "api";
    int capacity = authentication ? authCapacity : generalCapacity;
    Decision decision = limiter.acquire(group + ":" + request.getRemoteAddr(), capacity, window);
    response.setHeader("X-RateLimit-Limit", Integer.toString(capacity));
    if (decision.allowed()) {
      chain.doFilter(request, response);
      return;
    }

    response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(decision.retryAfterSeconds()));
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.TOO_MANY_REQUESTS,
            "Bạn đã gửi quá nhiều yêu cầu. Vui lòng chờ rồi thử lại.");
    problem.setType(URI.create("https://teachmate.example/problems/rate-limit-exceeded"));
    problem.setTitle("Vượt quá giới hạn yêu cầu");
    problem.setProperty("code", "RATE_LIMIT_EXCEEDED");
    problem.setProperty("correlationId", request.getAttribute(CorrelationIdFilter.ATTRIBUTE));
    problem.setProperty("retryAfterSeconds", decision.retryAfterSeconds());
    json.writeValue(response.getOutputStream(), problem);
  }
}
