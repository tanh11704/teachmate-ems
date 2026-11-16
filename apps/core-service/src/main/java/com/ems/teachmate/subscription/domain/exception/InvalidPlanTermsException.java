package com.ems.teachmate.subscription.domain.exception;

public class InvalidPlanTermsException extends RuntimeException {
  public InvalidPlanTermsException(String message) {
    super(message);
  }
}
