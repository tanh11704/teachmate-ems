package com.ems.teachmate.moderation.domain.exception;

public class ModerationAccessDeniedException extends RuntimeException {
  public ModerationAccessDeniedException() {
    super("Bạn không có quyền thực hiện thao tác kiểm duyệt này.");
  }
}
