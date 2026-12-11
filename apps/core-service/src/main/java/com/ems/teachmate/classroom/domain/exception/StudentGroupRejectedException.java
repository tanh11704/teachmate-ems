package com.ems.teachmate.classroom.domain.exception;

public class StudentGroupRejectedException extends RuntimeException {
  private final StudentGroupRejection reason;

  public StudentGroupRejectedException(StudentGroupRejection reason) {
    super(reason.message());
    this.reason = reason;
  }

  public StudentGroupRejection reason() {
    return reason;
  }

  public String code() {
    return reason.code();
  }

  public String field() {
    return reason == StudentGroupRejection.MEMBER_NOT_IN_CLASSROOM ? "/enrollmentIds" : "/name";
  }
}
