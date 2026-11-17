package com.ems.teachmate.subscription.domain.model;

import com.ems.teachmate.subscription.domain.exception.InvalidPlanCodeException;
import java.util.regex.Pattern;

public record PlanCode(String value) {
  private static final Pattern FORMAT = Pattern.compile("^[A-Z][A-Z0-9_]{2,39}$");

  public PlanCode {
    if (value == null || !FORMAT.matcher(value).matches()) {
      throw new InvalidPlanCodeException();
    }
  }
}
