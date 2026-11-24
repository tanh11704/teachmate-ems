package com.ems.teachmate.featureflag.domain.exception;

public class FeatureFlagKeyTakenException extends RuntimeException {
  public FeatureFlagKeyTakenException() {
    super("Mã cờ đã tồn tại.");
  }
}
