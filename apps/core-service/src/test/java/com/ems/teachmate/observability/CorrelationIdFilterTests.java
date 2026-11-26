package com.ems.teachmate.observability;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorrelationIdFilterTests {

  private final CorrelationIdFilter filter = new CorrelationIdFilter();

  @Test
  void prefixesGeneratedIdAndClearsMdc() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader(CorrelationIdFilter.HEADER, "request-123");
    MockHttpServletResponse response = new MockHttpServletResponse();

    filter.doFilter(
        request,
        response,
        (ignoredRequest, ignoredResponse) -> {
          String id = response.getHeader(CorrelationIdFilter.HEADER);
          assertThat(MDC.get(CorrelationIdFilter.ATTRIBUTE)).isEqualTo(id);
          assertThat(request.getAttribute(CorrelationIdFilter.ATTRIBUTE)).isEqualTo(id);
        });

    assertThat(response.getHeader(CorrelationIdFilter.HEADER))
        .matches("request-123\\.[0-9a-f-]{36}");
    assertThat(MDC.get("correlationId")).isNull();
  }

  @Test
  void generatesDifferentIdsForRequestsWithTheSameHeader() throws Exception {
    assertThat(correlationId("request-123")).isNotEqualTo(correlationId("request-123"));
  }

  @Test
  void truncatesClientPrefixToFitTheGeneratedId() throws Exception {
    String id = correlationId("x".repeat(128));
    assertThat(id).hasSize(128).matches("[A-Za-z0-9._-]{1,128}").matches("x{91}\\.[0-9a-f-]{36}");
  }

  private String correlationId(String header) throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader(CorrelationIdFilter.HEADER, header);
    MockHttpServletResponse response = new MockHttpServletResponse();
    filter.doFilter(request, response, (ignoredRequest, ignoredResponse) -> {});
    return response.getHeader(CorrelationIdFilter.HEADER);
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
