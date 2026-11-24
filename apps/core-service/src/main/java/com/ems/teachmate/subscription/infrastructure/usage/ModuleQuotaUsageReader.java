package com.ems.teachmate.subscription.infrastructure.usage;

import com.ems.teachmate.classroom.application.port.in.ClassroomUsageQuery;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.subscription.application.port.out.QuotaUsageReader;
import com.ems.teachmate.subscription.domain.model.QuotaCode;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ModuleQuotaUsageReader implements QuotaUsageReader {
  private final ClassroomUsageQuery classrooms;
  private final AccountLookupUseCase accounts;

  public Map<QuotaCode, Long> usage(UUID workspaceId) {
    return Map.of(
        QuotaCode.CLASSROOMS,
        classrooms.countActive(workspaceId),
        QuotaCode.TEACHER_SEATS,
        accounts.countActiveStaff(workspaceId));
  }
}
