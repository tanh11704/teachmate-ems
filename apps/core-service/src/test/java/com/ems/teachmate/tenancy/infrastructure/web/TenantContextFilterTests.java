package com.ems.teachmate.tenancy.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import tools.jackson.databind.ObjectMapper;

class TenantContextFilterTests {
  @AfterEach
  void clearAuthentication() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void defaultFilterKeepsTheSharedCrossTenantProblemCode() throws Exception {
    Jwt token =
        Jwt.withTokenValue("test-token")
            .header("alg", "HS256")
            .subject(UUID.randomUUID().toString())
            .claim("memberships", List.of(UUID.randomUUID().toString()))
            .build();
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(token));
    TenantContextFilter filter =
        new TenantContextFilter("/api/v1/classrooms", new TenantProblemWriter(new ObjectMapper()));
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/classrooms");
    request.addHeader(TenantContextFilter.HEADER, UUID.randomUUID().toString());
    MockHttpServletResponse response = new MockHttpServletResponse();
    MockFilterChain chain = new MockFilterChain();

    filter.doFilter(request, response, chain);

    assertThat(response.getStatus()).isEqualTo(403);
    assertThat(response.getContentType()).startsWith("application/problem+json");
    assertThat(response.getContentAsString()).contains("\"CROSS_TENANT_ACCESS_DENIED\"");
    assertThat(chain.getRequest()).isNull();
  }
}
