package com.ems.teachmate.featureflag.application.query;

import java.util.List;

public record FlagChangePage(List<FlagChangeView> items, FlagChangeCursor nextCursor) {
  public FlagChangePage {
    items = List.copyOf(items);
  }
}
