package com.ems.teachmate.subscription.domain.model;

public enum QuotaUsageStatus {
  OK,
  NEAR_LIMIT,
  REACHED,
  UNMEASURED;
  public static final double NEAR_LIMIT_RATIO = 0.8;

  public static QuotaUsageStatus of(QuotaLimit limit, Long used) {
    if (used == null) return UNMEASURED;
    if (limit.unlimited()) return OK;
    if (!limit.allows(used)) return REACHED;
    return used >= (long) Math.ceil(limit.limit() * NEAR_LIMIT_RATIO) ? NEAR_LIMIT : OK;
  }
}
