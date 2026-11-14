package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.assessment.application.query.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;

public interface BlueprintGenerationStore {
  Optional<BlueprintGeneration> findGeneration(TenantContext tenant, UUID generationId);

  boolean existsElsewhere(UUID generationId, UUID workspaceId);

  Optional<BlueprintGeneration> latest(TenantContext tenant, UUID assessmentId);

  void save(TenantContext tenant, BlueprintGeneration generation);
}
