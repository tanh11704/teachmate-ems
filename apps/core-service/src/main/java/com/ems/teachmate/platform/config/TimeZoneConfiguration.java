package com.ems.teachmate.platform.config;

import jakarta.annotation.PostConstruct;
import java.time.ZoneId;
import java.util.TimeZone;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TimeZoneConfiguration {
  private final ZoneId zoneId;

  public TimeZoneConfiguration(
      @Value("${teachmate.time-zone:Asia/Ho_Chi_Minh}") String configuredZone) {
    this.zoneId = ZoneId.of(configuredZone);
  }

  @PostConstruct
  void configureDefaultTimeZone() {
    TimeZone.setDefault(TimeZone.getTimeZone(zoneId));
  }
}
