package com.ems.teachmate.telemetry.infrastructure.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("teachmate.telemetry")
public record TelemetryProperties(
    @DefaultValue("262144") int maxBatchBytes, @DefaultValue("PT5M") Duration clockSkew) {
  public TelemetryProperties {
    if (maxBatchBytes <= 0 || maxBatchBytes == Integer.MAX_VALUE || clockSkew.isNegative()) {
      throw new IllegalArgumentException("Giới hạn telemetry không hợp lệ.");
    }
  }
}
