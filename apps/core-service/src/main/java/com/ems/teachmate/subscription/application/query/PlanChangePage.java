package com.ems.teachmate.subscription.application.query;

import java.util.List;

public record PlanChangePage(List<PlanChangeView> items, PlanChangeCursor nextCursor) {
  public PlanChangePage {
    items = List.copyOf(items);
  }
}
