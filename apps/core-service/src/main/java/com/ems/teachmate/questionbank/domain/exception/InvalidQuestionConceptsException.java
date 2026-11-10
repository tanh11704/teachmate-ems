package com.ems.teachmate.questionbank.domain.exception;

public class InvalidQuestionConceptsException extends RuntimeException {
  public InvalidQuestionConceptsException() {
    super("Mỗi câu hỏi gắn tối đa 12 concept, không trùng nhau và chỉ một concept chính.");
  }
}
