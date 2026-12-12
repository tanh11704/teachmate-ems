package com.ems.teachmate.assessment.application.query;

import com.ems.teachmate.assessment.domain.model.AssessmentAssignment;
import com.ems.teachmate.assessment.domain.model.DiagnosticScopeCoverage;
import java.util.Map;
import java.util.UUID;

public record DiagnosticScopeView(
    AssessmentAssignment assignment,
    DiagnosticScopeCoverage coverage,
    Map<UUID, ConceptLabel> labels) {
  public DiagnosticScopeView {
    labels = Map.copyOf(labels);
  }
}
