package com.ems.teachmate.organization.domain.exception;

public class OrganizationNotFoundException extends RuntimeException {
  public OrganizationNotFoundException() {
    super("Không tìm thấy tổ chức trong không gian làm việc hiện tại.");
  }
}
