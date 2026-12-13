package com.ems.teachmate.questionbank.application.port.in;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface GetQuestionUsageStatistics {
  Statistics get(TenantContext tenant, UUID questionId, int version);

  record Statistics(long usageCount, long exposureCount, long answeredCount) {}
}
