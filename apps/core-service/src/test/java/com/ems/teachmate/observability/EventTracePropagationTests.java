package com.ems.teachmate.observability;

import static org.assertj.core.api.Assertions.assertThat;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.context.propagation.ContextPropagators;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

class EventTracePropagationTests {

  @Test
  void propagatesW3cContextThroughEventHeaders() {
    OpenTelemetry telemetry =
        new OpenTelemetry() {
          @Override
          public io.opentelemetry.api.trace.TracerProvider getTracerProvider() {
            return io.opentelemetry.api.trace.TracerProvider.noop();
          }

          @Override
          public io.opentelemetry.api.metrics.MeterProvider getMeterProvider() {
            return io.opentelemetry.api.metrics.MeterProvider.noop();
          }

          @Override
          public ContextPropagators getPropagators() {
            return ContextPropagators.create(W3CTraceContextPropagator.getInstance());
          }
        };
    EventTracePropagation propagation = new EventTracePropagation(telemetry);
    SpanContext spanContext =
        SpanContext.createFromRemoteParent(
            "0123456789abcdef0123456789abcdef",
            "0123456789abcdef",
            TraceFlags.getSampled(),
            TraceState.getDefault());
    HashMap<String, String> headers = new HashMap<String, String>();

    try (Scope ignored = Context.root().with(Span.wrap(spanContext)).makeCurrent()) {
      propagation.inject(headers);
    }

    assertThat(headers).containsKey("traceparent");
    String traceId =
        propagation.extract(
            headers, () -> Span.fromContext(Context.current()).getSpanContext().getTraceId());
    assertThat(traceId).isEqualTo(spanContext.getTraceId());
    assertThat(Span.fromContext(Context.current()).getSpanContext().isValid()).isFalse();
  }
}
