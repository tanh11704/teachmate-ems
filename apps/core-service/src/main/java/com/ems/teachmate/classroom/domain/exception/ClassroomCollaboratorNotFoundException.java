package com.ems.teachmate.classroom.domain.exception;

public class ClassroomCollaboratorNotFoundException extends RuntimeException {
  public ClassroomCollaboratorNotFoundException() {
    super("Không tìm thấy lời mời cộng tác.");
  }
}
