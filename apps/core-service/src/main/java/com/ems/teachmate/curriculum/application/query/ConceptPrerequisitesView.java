package com.ems.teachmate.curriculum.application.query;

import java.util.List;

public record ConceptPrerequisitesView(
    List<ConceptLink> prerequisites, List<ConceptLink> dependents) {
  public ConceptPrerequisitesView {
    prerequisites = List.copyOf(prerequisites);
    dependents = List.copyOf(dependents);
  }
}
