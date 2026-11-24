package com.ems.teachmate.featureflag.domain.exception;

public class FlagTenantNotFoundException extends RuntimeException {
  public FlagTenantNotFoundException() {
    super("Không tìm thấy tenant.");
  }
}
