package com.ems.teachmate.tenancy.infrastructure.web;

import com.ems.teachmate.observability.CorrelationIdFilter;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

public class TenantContextFilter extends OncePerRequestFilter {
  public static final String HEADER = "X-Tenant-Id";
  public static final String ATTRIBUTE = "tenantContext";
  private final RequestMatcher tenantPath;
  private final TenantProblemWriter problems;
  private final String deniedCode;

  public TenantContextFilter(String tenantPathPrefix, TenantProblemWriter problems) {
    this(tenantPathPrefix, problems, "CROSS_TENANT_ACCESS_DENIED");
  }

  public TenantContextFilter(
      String tenantPathPrefix, TenantProblemWriter problems, String deniedCode) {
    this(request -> request.getRequestURI().startsWith(tenantPathPrefix), problems, deniedCode);
  }

  public TenantContextFilter(RequestMatcher tenantPath, TenantProblemWriter problems) {
    this(tenantPath, problems, "CROSS_TENANT_ACCESS_DENIED");
  }

  private TenantContextFilter(
      RequestMatcher tenantPath, TenantProblemWriter problems, String deniedCode) {
    this.tenantPath = tenantPath;
    this.problems = problems;
    this.deniedCode = deniedCode;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !tenantPath.matches(request);
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (!(authentication instanceof JwtAuthenticationToken jwt)) {
      chain.doFilter(request, response);
      return;
    }
    UUID tenantId;
    try {
      tenantId = UUID.fromString(request.getHeader(HEADER));
    } catch (RuntimeException exception) {
      problems.missing(response);
      return;
    }
    List<String> memberships = jwt.getToken().getClaimAsStringList("memberships");
    if ((memberships == null ? List.<String>of() : memberships)
        .stream().noneMatch(tenantId.toString()::equals)) {
      problems.denied(response, deniedCode);
      return;
    }
    TenantContext context =
        new TenantContext(
            tenantId,
            UUID.fromString(jwt.getToken().getSubject()),
            (String) request.getAttribute(CorrelationIdFilter.ATTRIBUTE));
    request.setAttribute(ATTRIBUTE, context);
    try (MDC.MDCCloseable ignored = MDC.putCloseable("tenantId", tenantId.toString())) {
      chain.doFilter(request, response);
    }
  }
}
