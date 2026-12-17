package com.ems.teachmate.attempt.application.port.in;

import com.ems.teachmate.attempt.domain.model.AttemptAnswer;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Map;
import java.util.UUID;

public interface AttemptAnswers {
  AttemptAnswer save(TenantContext tenant, UUID attemptId, UUID questionId, AnswerCommand command);

  AttemptAnswer clear(
      TenantContext tenant, UUID attemptId, UUID questionId, Integer expectedVersion);

  record AnswerCommand(
      Integer expectedVersion, String selectedKey, Map<String, Boolean> statements, String text) {}
}
