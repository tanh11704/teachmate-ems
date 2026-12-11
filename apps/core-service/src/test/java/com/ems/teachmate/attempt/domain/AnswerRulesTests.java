package com.ems.teachmate.attempt.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.AnswerValue.ChoiceAnswer;
import com.ems.teachmate.attempt.domain.model.AnswerValue.ShortTextAnswer;
import com.ems.teachmate.attempt.domain.model.AnswerValue.TrueFalseAnswer;
import com.ems.teachmate.attempt.domain.service.AnswerRules;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AnswerRulesTests {
  private static final List<String> KEYS = List.of("A", "B", "C", "D");

  @Test
  void usesOnlyTheSnapshotKeysForChoice() {
    assertThat(AnswerRules.validate(QuestionType.MULTIPLE_CHOICE, KEYS, null, "B", null, null))
        .isEqualTo(new ChoiceAnswer("B"));
    assertInvalid(QuestionType.MULTIPLE_CHOICE, "E", null, null, "/selectedKey");
    assertInvalid(QuestionType.MULTIPLE_CHOICE, null, null, null, "/selectedKey");
    assertInvalid(QuestionType.MULTIPLE_CHOICE, "B", null, "1", "/text");
  }

  @Test
  void acceptsPartialTrueFalseAndCopiesTheMap() {
    Map<String, Boolean> partial = new HashMap<>(Map.of("A", true, "C", false));
    TrueFalseAnswer answer =
        (TrueFalseAnswer)
            AnswerRules.validate(QuestionType.TRUE_FALSE, KEYS, null, null, partial, null);
    partial.clear();
    assertThat(answer.statements())
        .containsExactlyInAnyOrderEntriesOf(Map.of("A", true, "C", false));
    assertInvalid(QuestionType.TRUE_FALSE, null, partial, null, "/statements");
    assertInvalid(QuestionType.TRUE_FALSE, null, Map.of("E", false), null, "/statements");
    partial.put("A", null);
    assertInvalid(QuestionType.TRUE_FALSE, null, partial, null, "/statements");
  }

  @ParameterizedTest
  @ValueSource(strings = {"-", "1,", "-1,5", "12"})
  void acceptsAndTrimsShortDrafts(String text) {
    assertThat(
            AnswerRules.validate(
                QuestionType.SHORT_ANSWER, List.of(), 4, null, null, " " + text + " "))
        .isEqualTo(new ShortTextAnswer(text));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " ", "1-2", "1,,2", "--1", "abc", "12345", "１"})
  void rejectsShortDraftsWithInvalidCharactersPositionsOrLength(String text) {
    assertInvalid(QuestionType.SHORT_ANSWER, null, null, text, "/text");
  }

  @Test
  void usesThePinnedShortAnswerLimit() {
    assertThatThrownBy(
            () -> AnswerRules.validate(QuestionType.SHORT_ANSWER, List.of(), 2, null, null, "1,2"))
        .isInstanceOfSatisfying(
            AttemptException.class, ex -> assertThat(ex.field()).isEqualTo("/text"));
  }

  @Test
  void essaysAreUnsupported() {
    assertThatThrownBy(
            () -> AnswerRules.validate(QuestionType.ESSAY, List.of(), null, null, null, "2"))
        .isInstanceOfSatisfying(
            AttemptException.class,
            ex -> assertThat(ex.error()).isEqualTo(AttemptError.ANSWER_TYPE_UNSUPPORTED));
  }

  private void assertInvalid(
      QuestionType type, String key, Map<String, Boolean> statements, String text, String field) {
    assertThatThrownBy(() -> AnswerRules.validate(type, KEYS, 4, key, statements, text))
        .isInstanceOfSatisfying(
            AttemptException.class,
            ex -> {
              assertThat(ex.error()).isEqualTo(AttemptError.ANSWER_INVALID);
              assertThat(ex.field()).isEqualTo(field);
            });
  }
}
