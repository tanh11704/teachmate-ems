package com.ems.teachmate.curriculum.domain.model;

import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/** Ordering rules shared by chapters, lessons and concepts among their siblings. */
public final class SiblingOrder {
  private SiblingOrder() {}

  /** A new item is appended after the last sibling. */
  public static int next(List<Integer> siblingSortOrders) {
    return siblingSortOrders.stream().mapToInt(Integer::intValue).max().orElse(-1) + 1;
  }

  /** A reorder must list every current sibling exactly once, so nothing is lost or duplicated. */
  public static void requireSameSiblings(List<UUID> requested, List<UUID> current, String field) {
    if (requested == null
        || requested.size() != current.size()
        || new HashSet<UUID>(requested).size() != requested.size()
        || !new HashSet<UUID>(requested).equals(new HashSet<UUID>(current)))
      throw new InvalidCurriculumDataException(CurriculumErrorCode.ORDER_INVALID, field);
  }
}
