package com.ems.teachmate.questionbank.infrastructure.suggestion;

import com.ems.teachmate.questionbank.application.port.out.ConceptSuggester;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class LexicalConceptSuggester implements ConceptSuggester {
  private static final Pattern MARKUP =
      Pattern.compile(
          "\\$\\$(?s:.*?)\\$\\$|(?<!\\$)\\$(?!\\$)[^$\\r\\n]*\\$|!\\[[^\\]\\r\\n]*]\\([^\\r\\n)]*\\)");
  private static final Pattern MARKS = Pattern.compile("\\p{M}+");
  private static final Pattern TOKEN_SEPARATOR = Pattern.compile("[^\\p{L}\\p{N}]+");

  @Override
  public String modelVersion() {
    return "lexical-concept-v1";
  }

  @Override
  public List<ScoredConcept> suggest(String questionContent, List<ConceptOption> catalog) {
    Set<String> content =
        tokens(MARKUP.matcher(questionContent == null ? "" : questionContent).replaceAll(" "));
    if (content.isEmpty()) return List.of();
    return catalog.stream()
        .map(option -> score(option, content))
        .filter(candidate -> candidate.confidence() >= 0.2)
        .sorted(
            Comparator.comparingDouble(ScoredConcept::confidence)
                .reversed()
                .thenComparing(ScoredConcept::conceptId))
        .limit(3)
        .toList();
  }

  private static ScoredConcept score(ConceptOption option, Set<String> content) {
    double score =
        0.7 * share(tokens(option.name()), content)
            + 0.3 * share(tokens(option.lessonName()), content);
    return new ScoredConcept(
        option.conceptId(), Math.round(Math.clamp(score, 0, 1) * 1000) / 1000.0);
  }

  private static double share(Set<String> terms, Set<String> content) {
    if (terms.isEmpty()) return 0;
    return (double) terms.stream().filter(content::contains).count() / terms.size();
  }

  private static Set<String> tokens(String text) {
    String normalized =
        MARKS
            .matcher(Normalizer.normalize(text, Normalizer.Form.NFD))
            .replaceAll("")
            .toLowerCase(Locale.ROOT)
            .replace('đ', 'd');
    return Arrays.stream(TOKEN_SEPARATOR.split(normalized))
        .filter(token -> token.codePointCount(0, token.length()) >= 2)
        .collect(Collectors.toSet());
  }
}
