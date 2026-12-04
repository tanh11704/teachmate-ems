package com.ems.teachmate.moderation.domain.exception;

public class AppealExistsException extends RuntimeException {
  public AppealExistsException() {
    super("Quyết định này đã có khiếu nại.");
  }
}
