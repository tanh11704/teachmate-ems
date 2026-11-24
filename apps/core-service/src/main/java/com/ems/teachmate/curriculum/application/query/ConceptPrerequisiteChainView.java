package com.ems.teachmate.curriculum.application.query;

import java.util.List;

public record ConceptPrerequisiteChainView(List<Item> items) {
  public ConceptPrerequisiteChainView {
    items = List.copyOf(items);
  }

  public record Item(ConceptLink concept, int depth) {}
}
