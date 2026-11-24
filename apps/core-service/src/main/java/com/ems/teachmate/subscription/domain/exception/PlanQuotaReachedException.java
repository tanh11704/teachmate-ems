package com.ems.teachmate.subscription.domain.exception;

import com.ems.teachmate.subscription.domain.model.QuotaCode;
import java.util.Locale;

public class PlanQuotaReachedException extends RuntimeException {
  private final String planName;
  private final QuotaCode quota;
  private final int limit;
  private final long used;

  public PlanQuotaReachedException(String planName, QuotaCode quota, int limit, long used) {
    super(
        "Không gian làm việc đã dùng "
            + used
            + "/"
            + limit
            + " "
            + quota.displayName().toLowerCase(Locale.ROOT)
            + " theo gói "
            + planName
            + ". Hãy liên hệ chủ không gian làm việc để giải phóng hạn mức hoặc nâng cấp gói.");
    this.planName = planName;
    this.quota = quota;
    this.limit = limit;
    this.used = used;
  }

  public String planName() {
    return planName;
  }

  public QuotaCode quota() {
    return quota;
  }

  public int limit() {
    return limit;
  }

  public long used() {
    return used;
  }
}
