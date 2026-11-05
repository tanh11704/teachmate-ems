package com.ems.teachmate.organization.domain.exception;

public class MemberAlreadyExistsException extends RuntimeException {
  public MemberAlreadyExistsException() {
    super("Tài khoản này đã có vai trò tương ứng trong tổ chức.");
  }
}
