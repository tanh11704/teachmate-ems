package com.ems.teachmate.observability;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorrelationIdFilterTests {

  private final CorrelationIdFilter filter = new CorrelationIdFilter();

  @Test
  void echoesSafeIncomingIdAndClearsMdc() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader(CorrelationIdFilter.HEADER, "request-123");
    MockHttpServletResponse response = new MockHttpServletResponse();

    filter.doFilter(
        request,
        response,
        (ignoredRequest, ignoredResponse) -> {
          assertThat(MDC.get("correlationId")).isEqualTo("request-123");
          assertThat(request.getAttribute("correlationId")).isEqualTo("request-123");
        });

    assertThat(response.getHeader(CorrelationIdFilter.HEADER)).isEqualTo("request-123");
    assertThat(MDC.get("correlationId")).isNull();
  }

  @Test
  void replacesUnsafeIncomingId() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader(CorrelationIdFilter.HEADER, "bad\nvalue");
    MockHttpServletResponse response = new MockHttpServletResponse();

    filter.doFilter(request, response, (ignoredRequest, ignoredResponse) -> {});

    assertThat(response.getHeader(CorrelationIdFilter.HEADER)).matches("[0-9a-f-]{36}");
    assertThat(MDC.get("correlationId")).isNull();
  }
}
