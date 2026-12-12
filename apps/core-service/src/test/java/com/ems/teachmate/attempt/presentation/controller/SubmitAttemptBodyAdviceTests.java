package com.ems.teachmate.attempt.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpInputMessage;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.mock.web.MockHttpServletRequest;

class SubmitAttemptBodyAdviceTests {
  @Test
  void capturesOnceAfterEndOfBodyAndBeforeDeserialization() throws IOException {
    byte[] bytes = "{\"answerVersions\":{}}".getBytes(StandardCharsets.UTF_8);
    MockHttpServletRequest request = new MockHttpServletRequest();
    Instant received = Instant.parse("2026-12-04T10:00:00.001Z");
    Clock clock = mock(Clock.class);
    ByteArrayInputStream stream = new ByteArrayInputStream(bytes);
    when(clock.instant())
        .thenAnswer(
            call -> {
              assertThat(stream.available()).isZero();
              return Clock.fixed(received, ZoneOffset.UTC).instant();
            });
    SubmitAttemptBodyAdvice advice = new SubmitAttemptBodyAdvice(request, clock);

    HttpInputMessage buffered =
        advice.beforeBodyRead(
            new MockHttpInputMessage(stream), null, SubmitAttemptRequest.class, null);

    assertThat(request.getAttribute(SubmitAttemptBodyAdvice.RECEIVED_AT)).isEqualTo(received);
    assertThat(buffered.getBody().readAllBytes()).isEqualTo(bytes);
    verify(clock, times(1)).instant();
  }
}
