package com.ems.teachmate.platform.upload;

public class InvalidFileUploadException extends RuntimeException {
  private final String code;

  public InvalidFileUploadException(String code, String message) {
    super(message);
    this.code = code;
  }

  public String code() {
    return code;
  }
}
