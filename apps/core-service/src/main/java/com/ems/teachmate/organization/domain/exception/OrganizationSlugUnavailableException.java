package com.ems.teachmate.organization.domain.exception;

public class OrganizationSlugUnavailableException extends RuntimeException {
  public OrganizationSlugUnavailableException() {
    super("Đường dẫn định danh của tổ chức đã được sử dụng.");
  }
}
