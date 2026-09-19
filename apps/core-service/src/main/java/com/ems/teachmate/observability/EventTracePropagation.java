package com.ems.teachmate.observability;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.context.propagation.TextMapGetter;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/** Transport headers for domain events; not part of the versioned business payload. */
@Component
public class EventTracePropagation {

  private static final TextMapGetter<Map<String, String>> HEADER_GETTER =
      new TextMapGetter<>() {
        @Override
        public Iterable<String> keys(Map<String, String> carrier) {
          return carrier.keySet();
        }

        @Override
        public String get(Map<String, String> carrier, String key) {
          return carrier.get(key);
        }
      };

  private final OpenTelemetry openTelemetry;

  public EventTracePropagation(OpenTelemetry openTelemetry) {
    this.openTelemetry = openTelemetry;
  }

  public void inject(Map<String, String> headers) {
    openTelemetry
        .getPropagators()
        .getTextMapPropagator()
        .inject(Context.current(), headers, Map::put);
  }

  public <T> T extract(Map<String, String> headers, Supplier<T> consumer) {
    Context parent =
        openTelemetry
            .getPropagators()
            .getTextMapPropagator()
            .extract(Context.current(), headers, HEADER_GETTER);
    try (Scope ignored = parent.makeCurrent()) {
      return consumer.get();
    }
  }
}
