package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.assessment.domain.Diagnostic;
import java.util.*;

public interface DiagnosticStore {
  void lockCreation(UUID id);

  Diagnostic save(Diagnostic diagnostic);

  Optional<Diagnostic> findForUpdate(UUID workspaceId, UUID id);

  List<Diagnostic> findAll(UUID workspaceId, UUID studentId);
}
