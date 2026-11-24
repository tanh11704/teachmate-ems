package com.ems.teachmate.featureflag.domain.exception;

public class InvalidFlagRuleException extends RuntimeException {
  public InvalidFlagRuleException() {
    super("Quy tắc hoặc lý do không hợp lệ.");
  }
}
