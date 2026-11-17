package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface QuestionPublisher {
  void pin(TenantContext tenant, UUID publicationId, UUID questionId, int version);
}
