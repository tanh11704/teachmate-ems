package com.ems.teachmate.guardian.domain.exception;

public abstract class GuardianException extends RuntimeException {
  protected GuardianException(String message) {
    super(message);
  }
}
