package com.ems.teachmate.questionbank.domain.exception;

import java.util.List;

public final class QuestionPackException extends RuntimeException {
  public enum Kind {
    NOT_FOUND,
    CONFLICT,
    VALIDATION
  }

  private final Kind kind;
  private final String code;
  private final List<Violation> errors;

  public QuestionPackException(Kind kind, String code, String message) {
    this(kind, code, message, List.of());
  }

  public QuestionPackException(List<Violation> errors) {
    this(
        Kind.VALIDATION,
        "PACK_VALIDATION_ERROR",
        "Vui lòng kiểm tra các trường của gói câu hỏi.",
        errors);
  }

  private QuestionPackException(Kind kind, String code, String message, List<Violation> errors) {
    super(message);
    this.kind = kind;
    this.code = code;
    this.errors = List.copyOf(errors);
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
