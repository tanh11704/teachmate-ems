package com.ems.teachmate.moderation.domain.exception;

public class ModerationTargetNotFoundException extends RuntimeException {
  public ModerationTargetNotFoundException() {
    super("Không tìm thấy tài khoản được báo cáo.");
  }
}
