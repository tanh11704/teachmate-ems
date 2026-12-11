package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.questionbank.application.port.out.ConceptSuggester.ConceptOption;
import com.ems.teachmate.questionbank.application.port.out.ConceptSuggester.ScoredConcept;
import com.ems.teachmate.questionbank.infrastructure.suggestion.LexicalConceptSuggester;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class LexicalConceptSuggesterTests {
  private final LexicalConceptSuggester suggester = new LexicalConceptSuggester();

  @Test
  void matchesVietnameseWithoutDiacriticsAndRoundsToThreeDecimals() {
    ConceptOption derivative = option(1, "Đạo hàm", "Tính đạo hàm");
    assertThat(suggester.modelVersion()).isEqualTo("lexical-concept-v1");
    assertThat(suggester.suggest("DAO HAM", List.of(derivative)))
        .containsExactly(new ScoredConcept(derivative.conceptId(), 0.9));
    assertThat(suggester.suggest("dao ham", List.of(option(2, "Đạo hàm riêng", "Tính"))))
        .containsExactly(new ScoredConcept(new UUID(0, 2), 0.467));
  }

  @Test
  void stripsInlineAndBlockMathAndImageMarkdown() {
    assertThat(
            suggester.suggest(
                "Tính x: $dao ham$ $$dao\nham$$ ![dao ham](dao-ham.png)",
                List.of(option(1, "đạo hàm", "Giải tích"))))
        .isEmpty();
  }

  @Test
  void usesTheFloorAndRanksAtMostThreeWithStableTieBreaking() {
    List<ConceptOption> catalog =
        IntStream.rangeClosed(1, 5).mapToObj(i -> option(i, "Hàm số", "Hàm số")).toList();
    List<ScoredConcept> result = suggester.suggest("ham so", catalog.reversed());
    assertThat(result).isEqualTo(suggester.suggest("ham so", catalog));
    assertThat(result)
        .extracting(ScoredConcept::conceptId)
        .containsExactly(new UUID(0, 1), new UUID(0, 2), new UUID(0, 3));
    assertThat(result).allSatisfy(row -> assertThat(row.confidence()).isBetween(0.2, 1.0));
    assertThat(suggester.suggest("ham", List.of(option(1, "ham so gia tri", "Phép tính"))))
        .isEmpty();
  }

  private ConceptOption option(long id, String concept, String lesson) {
    return new ConceptOption(new UUID(0, id), concept, "Giải tích", lesson, false);
  }
}
