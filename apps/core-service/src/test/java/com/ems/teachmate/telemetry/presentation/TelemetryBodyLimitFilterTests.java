package com.ems.teachmate.telemetry.presentation;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.observability.CorrelationIdFilter;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import tools.jackson.databind.ObjectMapper;

class TelemetryBodyLimitFilterTests {
  private final ObjectMapper json = new ObjectMapper();

  @AfterEach
  void clearAuthentication() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void appliesTheByteLimitWhenContentLengthIsUnknown() throws Exception {
    Jwt jwt = Jwt.withTokenValue("test-token").header("alg", "HS256").subject("student").build();
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    TelemetryBodyLimitFilter filter = new TelemetryBodyLimitFilter("/api/v1", 4, json);
    MockHttpServletResponse accepted = new MockHttpServletResponse();
    filter.doFilter(
        chunked("éé"),
        accepted,
        (request, response) ->
            assertThat(new String(request.getInputStream().readAllBytes(), StandardCharsets.UTF_8))
                .isEqualTo("éé"));
    assertThat(accepted.getStatus()).isEqualTo(200);

    MockHttpServletResponse oversized = new MockHttpServletResponse();
    filter.doFilter(
        chunked("ééa"),
        oversized,
        (request, response) -> {
          throw new AssertionError("Oversized body reached the handler");
        });
    assertThat(oversized.getStatus()).isEqualTo(413);
    assertThat(oversized.getContentType()).isEqualTo("application/problem+json");
    assertThat(oversized.getContentAsString())
        .contains("TELEMETRY_BATCH_TOO_LARGE", "tm70-chunked");
  }

  private MockHttpServletRequest chunked(String body) {
    MockHttpServletRequest request =
        new MockHttpServletRequest("POST", "/api/v1/telemetry/batch") {
          @Override
          public long getContentLengthLong() {
            return -1;
          }
        };
    request.setContent(body.getBytes(StandardCharsets.UTF_8));
    request.setAttribute(CorrelationIdFilter.ATTRIBUTE, "tm70-chunked");
    return request;
  }
}
