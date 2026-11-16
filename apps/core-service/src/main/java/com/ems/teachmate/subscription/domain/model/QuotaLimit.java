package com.ems.teachmate.subscription.domain.model;

import com.ems.teachmate.subscription.domain.exception.InvalidPlanTermsException;

public record QuotaLimit(Integer limit, boolean unlimited) {
  public QuotaLimit {
    if (unlimited) {
      if (limit != null) {
        throw new InvalidPlanTermsException("Hạn mức không giới hạn phải để trống giá trị.");
      }
    } else if (limit == null || limit < 0) {
      throw new InvalidPlanTermsException(
          "Hạn mức phải là số nguyên không âm hoặc không giới hạn với giá trị để trống.");
    }
  }

  public static QuotaLimit of(int limit) {
    return new QuotaLimit(limit, false);
  }

  public static QuotaLimit unbounded() {
    return new QuotaLimit(null, true);
  }

  /** Kiểm tra số lượng đã dùng còn dưới hạn mức để có thể thêm mới. */
  public boolean allows(long used) {
    return unlimited || used < limit;
  }
}
