package com.ems.teachmate.featureflag.domain.model;

import com.ems.teachmate.featureflag.domain.exception.InvalidFlagKeyException;

public record FlagKey(String value) {
  public FlagKey {
    if (value == null || !value.matches("^[A-Z][A-Z0-9_]{2,63}$"))
      throw new InvalidFlagKeyException();
  }
}
