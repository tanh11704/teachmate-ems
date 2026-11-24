package com.ems.teachmate.subscription.application.port.out;

import com.ems.teachmate.subscription.domain.model.QuotaCode;
import java.util.*;

public interface QuotaUsageReader {
  Map<QuotaCode, Long> usage(UUID workspaceId);
}
