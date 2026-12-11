package com.ems.teachmate.attempt.domain.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.random.RandomGenerator;

public final class AttemptOrder {
  private AttemptOrder() {}

  public record ItemRef(
      UUID questionId,
      int questionVersion,
      BigDecimal points,
      List<String> answerKeys,
      boolean multipleChoice) {
    public ItemRef {
      answerKeys = List.copyOf(answerKeys);
    }
  }

  public static List<AttemptItem> arrange(
      List<ItemRef> source,
      boolean shuffleQuestions,
      boolean shuffleAnswers,
      RandomGenerator random) {
    List<ItemRef> questions = new ArrayList<>(source);
    if (shuffleQuestions) shuffle(questions, random);
    List<AttemptItem> result = new ArrayList<>(questions.size());
    for (ItemRef item : questions) {
      List<String> answers = new ArrayList<>(item.answerKeys());
      if (shuffleAnswers && item.multipleChoice()) shuffle(answers, random);
      result.add(
          new AttemptItem(
              result.size() + 1,
              item.questionId(),
              item.questionVersion(),
              item.points(),
              answers));
    }
    return List.copyOf(result);
  }

  private static void shuffle(List<?> items, RandomGenerator random) {
    for (int i = items.size() - 1; i > 0; i--) {
      Collections.swap(items, i, random.nextInt(i + 1));
    }
  }
}
