package com.ems.teachmate.media.domain.exception;

public class MediaNotFoundException extends RuntimeException {
  public MediaNotFoundException() {
    super("Không tìm thấy hình ảnh hoặc hình ảnh đã bị xóa.");
  }
}
