package com.ems.teachmate.classroom.domain.exception;

public class ClassroomCollaboratorRejectedException extends RuntimeException {
  private final String code;
  private final String field;

  public ClassroomCollaboratorRejectedException(String code, String message) {
    this(code, "/email", message);
  }

  public ClassroomCollaboratorRejectedException(String code, String field, String message) {
    super(message);
    this.code = code;
    this.field = field;
  }

  public String field() {
    return field;
  }

  public String code() {
    return code;
  }
}
