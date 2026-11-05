package com.ems.teachmate.questionbank.domain.exception;

import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;

public class InvalidQuestionTransitionException extends RuntimeException {
  public InvalidQuestionTransitionException(QuestionLifecycle from, QuestionLifecycle to) {
    super("Không thể chuyển trạng thái câu hỏi từ " + from + " sang " + to + ".");
  }
}
