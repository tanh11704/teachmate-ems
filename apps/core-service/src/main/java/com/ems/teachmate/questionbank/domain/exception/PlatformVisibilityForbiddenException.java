package com.ems.teachmate.questionbank.domain.exception;

public class PlatformVisibilityForbiddenException extends RuntimeException {
  public PlatformVisibilityForbiddenException() {
    super("Chỉ quản trị nội dung nền tảng mới được đặt phạm vi Nền tảng.");
  }
}
