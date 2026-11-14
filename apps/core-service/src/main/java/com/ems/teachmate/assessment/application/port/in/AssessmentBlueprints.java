package com.ems.teachmate.assessment.application.port.in;

import com.ems.teachmate.assessment.application.query.*;
import com.ems.teachmate.assessment.domain.model.BlueprintCell;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.math.BigDecimal;
import java.util.*;

public interface AssessmentBlueprints {
  BlueprintView get(TenantContext tenant, UUID assessmentId);

  SaveResult save(
      TenantContext tenant,
      UUID assessmentId,
      int expectedVersion,
      BigDecimal pointsPerItem,
      List<BlueprintCell> cells);

  GenerationResult generate(
      TenantContext tenant,
      UUID assessmentId,
      UUID generationId,
      int blueprintVersion,
      int expectedItemsVersion,
      Long seed);

  record SaveResult(BlueprintView view, boolean changed) {}

  record GenerationResult(
      BlueprintGeneration generation, Map<UUID, ConceptLabel> labels, boolean created) {}
}
