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
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

public class RateLimitFilter extends OncePerRequestFilter {
  private final RateLimiter limiter;
  private final ObjectMapper json;
  private final String apiPrefix;
  private final int generalCapacity;
  private final int authCapacity;
  private final int sessionCapacity;
  private final Duration window;

  public RateLimitFilter(
      RateLimiter limiter,
      ObjectMapper json,
      String apiPrefix,
      int generalCapacity,
      int authCapacity,
      int sessionCapacity,
      Duration window) {
    this.limiter = limiter;
    this.json = json;
    this.apiPrefix = apiPrefix;
    this.generalCapacity = generalCapacity;
    this.authCapacity = authCapacity;
    this.sessionCapacity = sessionCapacity;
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
    boolean post = "POST".equals(request.getMethod());
    // Credentials, email confirmation and resend share the strict IP bucket. Session upkeep
    // (code exchange, refresh, logout) proves possession of a code or refresh cookie, so a class
    // behind one school IP must not exhaust the credential bucket just by opening the portals.
    boolean credential =
        post
            && Set.of(
                    apiPrefix + "/auth/login",
                    apiPrefix + "/auth/register",
                    apiPrefix + "/auth/email-verifications/confirm",
                    apiPrefix + "/auth/email-verifications/resend",
                    apiPrefix + "/auth/google")
                .contains(request.getRequestURI());
    boolean session =
        post
            && Set.of(
                    apiPrefix + "/auth/token",
                    apiPrefix + "/auth/refresh",
                    apiPrefix + "/auth/logout")
                .contains(request.getRequestURI());
    boolean authentication = credential || session;
    String group = credential ? "auth" : session ? "session" : "api";
    int capacity = credential ? authCapacity : session ? sessionCapacity : generalCapacity;
    Authentication principal = SecurityContextHolder.getContext().getAuthentication();
    String subject =
        !authentication && principal instanceof JwtAuthenticationToken jwt
            ? "account:" + jwt.getToken().getSubject()
            : "ip:" + request.getRemoteAddr();
    Decision decision = limiter.acquire(group + ":" + subject, capacity, window);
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
