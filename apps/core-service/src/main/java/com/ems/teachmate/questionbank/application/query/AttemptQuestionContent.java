package com.ems.teachmate.questionbank.application.query;

import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import java.util.List;
import java.util.UUID;

/**
 * Explicit allow-list: no correctness flags, expected answer, rubric, provenance or author notes.
 */
public record AttemptQuestionContent(
    UUID questionId,
    int version,
    String content,
    QuestionType type,
    List<Option> answerItems,
    Integer shortAnswerMaxLength,
    int expectedTimeSeconds) {
  public AttemptQuestionContent {
    answerItems = List.copyOf(answerItems);
  }

  public record Option(String itemKey, String content) {}

  public static AttemptQuestionContent from(Question question) {
    return new AttemptQuestionContent(
        question.id(),
        question.version(),
        question.content(),
        question.type(),
        question.answerItems().stream()
            .map(item -> new Option(item.itemKey(), item.content()))
            .toList(),
        question.shortAnswerMaxLength(),
        question.expectedTimeSeconds());
  }
}
