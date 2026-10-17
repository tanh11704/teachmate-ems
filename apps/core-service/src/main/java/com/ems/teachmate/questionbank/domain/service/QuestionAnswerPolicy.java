package com.ems.teachmate.questionbank.domain.service;

import com.ems.teachmate.questionbank.domain.exception.InvalidQuestionAnswerException;
import com.ems.teachmate.questionbank.domain.model.AnswerItem;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

public final class QuestionAnswerPolicy {
  public static final int GRADUATION_SHORT_ANSWER_MAX_LENGTH = 4;
  private static final Pattern SHORT_ANSWER = Pattern.compile("-?\\d+(,\\d+)?");
  private static final Set<String> KEYS = Set.of("A", "B", "C", "D");

  private QuestionAnswerPolicy() {}

  public static void validate(
      QuestionType type,
      List<AnswerItem> items,
      String shortAnswer,
      Integer shortAnswerMaxLength,
      String gradingGuide) {
    switch (type) {
      case MULTIPLE_CHOICE -> {
        requireNoWrittenAnswer(shortAnswer, shortAnswerMaxLength, gradingGuide);
        validateMultipleChoice(items);
      }
      case TRUE_FALSE -> {
        requireNoWrittenAnswer(shortAnswer, shortAnswerMaxLength, gradingGuide);
        validateTrueFalse(items);
      }
      case SHORT_ANSWER -> {
        requireNoItems(items);
        if (gradingGuide != null && !gradingGuide.isBlank()) invalidMixedConfiguration();
        validateShortAnswer(shortAnswer, shortAnswerMaxLength);
      }
      case ESSAY -> {
        requireNoItems(items);
        if (shortAnswer != null || shortAnswerMaxLength != null) invalidMixedConfiguration();
        validateEssay(gradingGuide);
      }
    }
  }

  private static void requireNoWrittenAnswer(
      String shortAnswer, Integer shortAnswerMaxLength, String gradingGuide) {
    if (shortAnswer != null || shortAnswerMaxLength != null || gradingGuide != null)
      invalidMixedConfiguration();
  }

  private static void requireNoItems(List<AnswerItem> items) {
    if (items != null && !items.isEmpty()) invalidMixedConfiguration();
  }

  private static void invalidMixedConfiguration() {
    throw new InvalidQuestionAnswerException(
        "Cấu hình đáp án không khớp với loại câu hỏi đã chọn.");
  }

  private static void validateMultipleChoice(List<AnswerItem> items) {
    validateFourItems(items);
    if (items.stream().filter(AnswerItem::correct).count() != 1)
      throw new InvalidQuestionAnswerException("Câu trắc nghiệm phải có đúng một đáp án đúng.");
  }

  private static void validateTrueFalse(List<AnswerItem> items) {
    validateFourItems(items);
  }

  private static void validateFourItems(List<AnswerItem> items) {
    if (items == null
        || items.size() != 4
        || !items.stream()
            .map(AnswerItem::itemKey)
            .collect(java.util.stream.Collectors.toSet())
            .equals(KEYS)
        || items.stream().anyMatch(item -> item.content() == null || item.content().isBlank())) {
      throw new InvalidQuestionAnswerException("Câu hỏi phải có đủ bốn ý A, B, C, D.");
    }
  }

  private static void validateShortAnswer(String answer, Integer maxLength) {
    if (maxLength == null || maxLength != GRADUATION_SHORT_ANSWER_MAX_LENGTH)
      throw new InvalidQuestionAnswerException(
          "Đáp án ngắn tốt nghiệp THPT sử dụng tối đa 4 ô ký tự.");
    String normalized = answer == null ? "" : answer.trim();
    if (normalized.length() > maxLength || !SHORT_ANSWER.matcher(normalized).matches())
      throw new InvalidQuestionAnswerException(
          "Đáp án ngắn chỉ gồm chữ số, một dấu phẩy thập phân và dấu trừ ở đầu, tối đa 4 ký tự.");
  }

  private static void validateEssay(String gradingGuide) {
    if (gradingGuide == null || gradingGuide.isBlank())
      throw new InvalidQuestionAnswerException("Câu tự luận phải có hướng dẫn chấm hoặc rubric.");
  }
}
