package com.ems.teachmate.moderation.infrastructure.ratelimit;

import com.ems.teachmate.moderation.application.port.out.ReportRateLimit;
import com.ems.teachmate.moderation.domain.exception.ReportRateLimitedException;
import com.ems.teachmate.platform.security.RateLimiter;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class RateLimiterReportRateLimit implements ReportRateLimit {
  private final RateLimiter limiter;
  private final int capacity;
  private final Duration window;

  RateLimiterReportRateLimit(
      RateLimiter limiter,
      @Value("${teachmate.moderation.report-limit.capacity}") int capacity,
      @Value("${teachmate.moderation.report-limit.window}") Duration window) {
    if (capacity < 1 || window.toMillis() < 1) {
      throw new IllegalArgumentException("Giới hạn báo cáo và cửa sổ thời gian phải lớn hơn 0.");
    }
    this.limiter = limiter;
    this.capacity = capacity;
    this.window = window;
  }

  @Override
  public void acquire(UUID reporterId) {
    RateLimiter.Decision decision =
        limiter.acquire("moderation-report:" + reporterId, capacity, window);
    if (!decision.allowed()) {
      throw new ReportRateLimitedException(decision.retryAfterSeconds());
    }
  }
}
