package com.ems.teachmate.assessment.application.port.in;

import com.ems.teachmate.assessment.application.query.DiagnosticContext;
import com.ems.teachmate.assessment.domain.Diagnostic;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;

public interface DiagnosticUseCase {
  DiagnosticContext context(TenantContext tenant);

  Diagnostic start(
      TenantContext tenant,
      UUID classroomId,
      String studentEmail,
      String subject,
      List<String> concepts,
      boolean scopeConfirmed,
      List<UUID> questionIds,
      UUID requestId);

  List<Diagnostic> list(TenantContext tenant);

  Diagnostic submit(TenantContext tenant, UUID id, Map<UUID, String> answers);
}
