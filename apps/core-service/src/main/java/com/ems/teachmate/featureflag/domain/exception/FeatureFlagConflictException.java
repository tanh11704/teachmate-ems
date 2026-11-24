package com.ems.teachmate.featureflag.domain.exception;

public class FeatureFlagConflictException extends RuntimeException {
  public FeatureFlagConflictException() {
    super("Cờ đã được thay đổi. Vui lòng tải lại dữ liệu.");
  }
}
