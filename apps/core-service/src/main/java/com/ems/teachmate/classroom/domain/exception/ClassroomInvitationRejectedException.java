package com.ems.teachmate.classroom.domain.exception;

public class ClassroomInvitationRejectedException extends RuntimeException {
  private final String code;

  public ClassroomInvitationRejectedException(String code, String message) {
    super(message);
    this.code = code;
  }

  public String code() {
    return code;
  }
}
