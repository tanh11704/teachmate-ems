package com.ems.teachmate.marketplace.domain.exception;

import java.util.List;

public final class QuestionPackListingException extends RuntimeException {
  public enum Kind {
    NOT_FOUND,
    BAD_REQUEST,
    CONFLICT,
    FORBIDDEN,
    VALIDATION
  }

  private final Kind kind;
  private final String code;
  private final List<Violation> errors;

  public QuestionPackListingException(Kind kind, String code, String message) {
    super(message);
    this.kind = kind;
    this.code = code;
    this.errors = List.of();
  }

  public QuestionPackListingException(String field, String code, String message) {
    super("Vui lòng kiểm tra các trường của gói câu hỏi.");
    this.kind = Kind.VALIDATION;
    this.code = "PACK_VALIDATION_ERROR";
    this.errors = List.of(new Violation(field, code, message));
  }

  public Kind kind() {
    return kind;
  }

  public String code() {
    return code;
  }

  public List<Violation> errors() {
    return errors;
  }

  public record Violation(String field, String code, String message) {}
}
