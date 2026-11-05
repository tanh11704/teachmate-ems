package com.ems.teachmate.media.domain.exception;

public class MediaAccessDeniedException extends RuntimeException {
  public MediaAccessDeniedException() {
    super("Bạn không có quyền thay đổi hình ảnh này.");
  }
}
