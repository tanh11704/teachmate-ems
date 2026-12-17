package com.ems.teachmate.attempt.domain.service;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

public final class ShortAnswerNormalizer {
  private static final Pattern WHITESPACE =
      Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
  private static final Pattern NUMBER = Pattern.compile("-?\\d+(,\\d+)?");

  private ShortAnswerNormalizer() {}

  public static Optional<String> normalize(String answer) {
    String value =
        WHITESPACE
            .matcher(Normalizer.normalize(answer, Normalizer.Form.NFKC))
            .replaceAll("")
            .toLowerCase(Locale.ROOT);
    if (!NUMBER.matcher(value).matches()) return Optional.empty();
    return Optional.of(
        new BigDecimal(value.replace(',', '.'))
            .stripTrailingZeros()
            .toPlainString()
            .replace('.', ','));
  }
}
