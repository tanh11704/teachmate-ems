package com.ems.teachmate.featureflag.domain.exception;

public class FeatureFlagNotFoundException extends RuntimeException {
  public FeatureFlagNotFoundException() {
    super("Không tìm thấy cờ tính năng.");
  }
}
