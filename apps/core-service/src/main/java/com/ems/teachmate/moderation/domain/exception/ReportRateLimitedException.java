package com.ems.teachmate.moderation.domain.exception;

public class ReportRateLimitedException extends RuntimeException {
  private final long retryAfterSeconds;

  public ReportRateLimitedException(long retryAfterSeconds) {
    super("Bạn đã đạt giới hạn gửi báo cáo. Vui lòng thử lại sau.");
    this.retryAfterSeconds = retryAfterSeconds;
  }

  public long retryAfterSeconds() {
    return retryAfterSeconds;
  }
}
