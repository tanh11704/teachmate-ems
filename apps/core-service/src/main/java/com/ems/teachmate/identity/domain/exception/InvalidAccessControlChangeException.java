package com.ems.teachmate.identity.domain.exception;

/** An audit record was constructed with an invalid internal shape. */
public class InvalidAccessControlChangeException extends RuntimeException {
  public InvalidAccessControlChangeException() {
    super("Thông tin nội bộ của nhật ký quyền không hợp lệ.");
  }
}
