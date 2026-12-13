package com.ems.teachmate.attempt.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ShortAnswerNormalizerTests {
  @ParameterizedTest
  @CsvSource(
      value = {"' １，５０ '|1,5", "'−０'|", "'-０'|0", "' 1  , 5 0 '|1,5", "05|5"},
      delimiter = '|')
  void appliesCompatibilityNormalizationAndDecimalCanonicalization(String input, String expected) {
    assertThat(ShortAnswerNormalizer.normalize(input))
        .isEqualTo(java.util.Optional.ofNullable(expected));
  }

  @ParameterizedTest
  @ValueSource(strings = {"1,", "-", ",", "1.5", "1e2", "+2", " A ", "1,2,3", "  "})
  void rejectsNonNumericOrIncompleteText(String input) {
    assertThat(ShortAnswerNormalizer.normalize(input)).isEmpty();
  }
}
