package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.questionbank.domain.exception.InvalidQuestionAnswerException;
import com.ems.teachmate.questionbank.domain.model.AnswerItem;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.questionbank.domain.service.QuestionAnswerPolicy;
import java.util.List;
import org.junit.jupiter.api.Test;

class QuestionAnswerPolicyTests {
  private static final List<AnswerItem> FOUR_ITEMS =
      List.of(
          new AnswerItem("A", "Ý A", true),
          new AnswerItem("B", "Ý B", false),
          new AnswerItem("C", "Ý C", false),
          new AnswerItem("D", "Ý D", false));

  @Test
  void acceptsTheFourGraduationExamQuestionModels() {
    assertThatCode(
            () ->
                QuestionAnswerPolicy.validate(
                    QuestionType.MULTIPLE_CHOICE, FOUR_ITEMS, null, null, null))
        .doesNotThrowAnyException();
    assertThatCode(
            () ->
                QuestionAnswerPolicy.validate(
                    QuestionType.TRUE_FALSE, FOUR_ITEMS, null, null, null))
        .doesNotThrowAnyException();
    assertThatCode(
            () ->
                QuestionAnswerPolicy.validate(
                    QuestionType.SHORT_ANSWER, List.of(), "-1,5", 4, null))
        .doesNotThrowAnyException();
    assertThatCode(
            () ->
                QuestionAnswerPolicy.validate(
                    QuestionType.ESSAY, List.of(), null, null, "Chấm theo rubric."))
        .doesNotThrowAnyException();
  }

  @Test
  void rejectsInvalidObjectiveAnswersAndAnswersLongerThanFourCells() {
    assertThatThrownBy(
            () ->
                QuestionAnswerPolicy.validate(
                    QuestionType.MULTIPLE_CHOICE,
                    FOUR_ITEMS.stream()
                        .map(item -> new AnswerItem(item.itemKey(), item.content(), true))
                        .toList(),
                    null,
                    null,
                    null))
        .isInstanceOf(InvalidQuestionAnswerException.class);
    assertThatThrownBy(
            () ->
                QuestionAnswerPolicy.validate(
                    QuestionType.SHORT_ANSWER, List.of(), "12,34", 4, null))
        .isInstanceOf(InvalidQuestionAnswerException.class)
        .hasMessageContaining("tối đa 4 ký tự");
  }
}
