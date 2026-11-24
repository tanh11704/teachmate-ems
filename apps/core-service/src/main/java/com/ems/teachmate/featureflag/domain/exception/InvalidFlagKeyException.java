package com.ems.teachmate.featureflag.domain.exception;

public class InvalidFlagKeyException extends RuntimeException {
  public InvalidFlagKeyException() {
    super("Mã cờ phải gồm 3–64 ký tự chữ hoa, số hoặc dấu gạch dưới, bắt đầu bằng chữ.");
  }
}
