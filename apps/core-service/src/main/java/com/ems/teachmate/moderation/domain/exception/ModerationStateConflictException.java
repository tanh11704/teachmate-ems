package com.ems.teachmate.moderation.domain.exception;

public class ModerationStateConflictException extends RuntimeException {
  public ModerationStateConflictException() {
    super("Hồ sơ kiểm duyệt đã thay đổi hoặc thao tác không còn khả dụng.");
  }
}
