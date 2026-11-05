package com.ems.teachmate.organization.domain.exception;

public class LastOwnerRequiredException extends RuntimeException {
  public LastOwnerRequiredException() {
    super("Tổ chức phải còn ít nhất một chủ sở hữu đang hoạt động.");
  }
}
