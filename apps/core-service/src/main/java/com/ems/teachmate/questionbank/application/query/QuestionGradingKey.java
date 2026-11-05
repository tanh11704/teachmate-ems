package com.ems.teachmate.questionbank.application.query;

import com.ems.teachmate.questionbank.domain.model.AnswerItem;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import java.util.List;
import java.util.UUID;

public record QuestionGradingKey(
    UUID questionId,
    int version,
    QuestionType type,
    List<AnswerItem> answerItems,
    String shortAnswer,
    Integer shortAnswerMaxLength,
    String gradingGuide) {
  public QuestionGradingKey {
    answerItems = List.copyOf(answerItems);
  }

  public static QuestionGradingKey from(Question question) {
    return new QuestionGradingKey(
        question.id(),
        question.version(),
        question.type(),
        question.answerItems(),
        question.shortAnswer(),
        question.shortAnswerMaxLength(),
        question.gradingGuide());
  }
}
