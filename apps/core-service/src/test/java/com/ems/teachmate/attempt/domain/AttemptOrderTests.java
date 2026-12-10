package com.ems.teachmate.attempt.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.attempt.domain.model.AttemptItem;
import com.ems.teachmate.attempt.domain.model.AttemptOrder;
import com.ems.teachmate.attempt.domain.model.AttemptOrder.ItemRef;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AttemptOrderTests {
  private final List<String> originalKeys = List.of("A", "B", "C", "D");
  private final ItemRef multipleChoice = ref(new ArrayList<>(originalKeys), true);
  private final ItemRef trueFalse = ref(originalKeys, false);
  private final ItemRef shortAnswer = ref(List.of(), false);
  private final ItemRef essay = ref(List.of(), false);
  private final List<ItemRef> source =
      new ArrayList<>(List.of(multipleChoice, trueFalse, shortAnswer, essay));

  @Test
  void noShuffleKeepsPublicationOrder() {
    List<AttemptItem> ordered = AttemptOrder.arrange(source, false, false, new Random(1));
    assertThat(ordered)
        .extracting(AttemptItem::questionId)
        .containsExactlyElementsOf(questionIds());
    assertThat(ordered).extracting(AttemptItem::position).containsExactly(1, 2, 3, 4);
    assertThat(ordered.getFirst().answerOrder()).isEqualTo(originalKeys);
  }

  @Test
  void questionShuffleRenumbersEveryTypeAndDoesNotMutateTheInput() {
    List<UUID> originalOrder = questionIds();
    List<AttemptItem> ordered = AttemptOrder.arrange(source, true, false, new Random(1));
    assertThat(ordered)
        .extracting(AttemptItem::questionId)
        .containsExactlyInAnyOrderElementsOf(originalOrder)
        .isNotEqualTo(originalOrder);
    assertThat(ordered).extracting(AttemptItem::position).containsExactly(1, 2, 3, 4);
    assertThat(questionIds()).isEqualTo(originalOrder);
  }

  @Test
  void answerShuffleOnlyReordersMultipleChoiceKeys() {
    List<AttemptItem> ordered = AttemptOrder.arrange(source, false, true, new Random(1));
    assertThat(ordered.get(0).answerOrder())
        .containsExactlyInAnyOrderElementsOf(originalKeys)
        .isNotEqualTo(originalKeys);
    assertThat(ordered.get(1).answerOrder()).containsExactlyElementsOf(originalKeys);
    assertThat(ordered.get(2).answerOrder()).isEmpty();
    assertThat(ordered.get(3).answerOrder()).isEmpty();
    assertThat(multipleChoice.answerKeys()).isEqualTo(originalKeys);
  }

  private List<UUID> questionIds() {
    return source.stream().map(ItemRef::questionId).toList();
  }

  private ItemRef ref(List<String> keys, boolean isMultipleChoice) {
    return new ItemRef(UUID.randomUUID(), 2, BigDecimal.ONE, keys, isMultipleChoice);
  }
}
