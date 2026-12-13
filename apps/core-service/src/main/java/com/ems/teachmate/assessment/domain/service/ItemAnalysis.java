package com.ems.teachmate.assessment.domain.service;

import com.ems.teachmate.assessment.domain.model.FinalizedItemResponse;
import com.ems.teachmate.assessment.domain.model.ItemAnalysisQuestion;
import com.ems.teachmate.assessment.domain.model.ItemAnalysisQuestion.Option;
import java.math.BigDecimal;
import java.util.*;

public final class ItemAnalysis {
  private ItemAnalysis() {}

  public static Result calculate(
      List<ItemAnalysisQuestion> questions,
      List<FinalizedItemResponse> revisions,
      int minimumSample) {
    Map<UUID, ItemAnalysisQuestion> pinned = new HashMap<>();
    for (ItemAnalysisQuestion question : questions) pinned.put(question.questionId(), question);

    Map<ResponseKey, Latest> latest = new HashMap<>();
    for (FinalizedItemResponse response : revisions) {
      ItemAnalysisQuestion question = pinned.get(response.questionId());
      if (question != null && question.questionVersion() == response.questionVersion()) {
        latest.merge(
            new ResponseKey(response.attemptId(), response.questionId()),
            new Latest(response, false),
            Latest::merge);
      }
    }

    Map<UUID, List<FinalizedItemResponse>> byQuestion = new HashMap<>();
    Map<UUID, AttemptTotal> totals = new HashMap<>();
    for (Latest revision : latest.values()) {
      FinalizedItemResponse response = revision.response();
      if (!revision.conflict() && response.eligible() && response.hasValidScore()) {
        byQuestion
            .computeIfAbsent(response.questionId(), ignored -> new ArrayList<>())
            .add(response);
        totals
            .computeIfAbsent(response.attemptId(), ignored -> new AttemptTotal())
            .add(response.score());
      }
    }
    List<Item> items = new ArrayList<>(questions.size());
    for (ItemAnalysisQuestion question : questions) {
      items.add(
          analyze(
              question,
              byQuestion.getOrDefault(question.questionId(), List.of()),
              totals,
              questions.size(),
              minimumSample));
    }
    return new Result(totals.size(), items);
  }

  private static Item analyze(
      ItemAnalysisQuestion question,
      List<FinalizedItemResponse> responses,
      Map<UUID, AttemptTotal> totals,
      int questionCount,
      int minimumSample) {
    int sampleSize = responses.size();
    long correct = responses.stream().filter(FinalizedItemResponse::isCorrect).count();
    Set<Flag> flags = EnumSet.noneOf(Flag.class);
    if (sampleSize < minimumSample) flags.add(Flag.SMALL_SAMPLE);
    boolean extreme = sampleSize > 0 && (correct == 0 || correct == sampleSize);
    if (extreme) flags.add(Flag.EXTREME_SCORES);

    Correlation correlation = new Correlation();
    if (questionCount > 1) {
      for (FinalizedItemResponse response : responses) {
        AttemptTotal total = totals.get(response.attemptId());
        if (total.count == questionCount) {
          correlation.add(
              response.score().doubleValue(),
              total.points.subtract(response.score()).doubleValue());
        }
      }
    }

    Double discrimination = null;
    if (questionCount == 1) flags.add(Flag.NO_REST_ITEMS);
    else if (correlation.count < minimumSample) flags.add(Flag.SMALL_DISCRIMINATION_SAMPLE);
    else if (!correlation.hasVariation()) flags.add(Flag.NO_SCORE_VARIATION);
    else if (!extreme) discrimination = correlation.value();

    Confidence confidence =
        sampleSize < minimumSample
            ? Confidence.INSUFFICIENT_DATA
            : flags.isEmpty() ? Confidence.SUFFICIENT_SAMPLE : Confidence.LIMITED;
    Double correctRate = sampleSize < minimumSample ? null : (double) correct / sampleSize;
    return new Item(
        question,
        sampleSize,
        correlation.count,
        correctRate,
        discrimination,
        confidence,
        List.copyOf(flags),
        distribution(question, responses));
  }

  private static Distribution distribution(
      ItemAnalysisQuestion question, List<FinalizedItemResponse> responses) {
    return switch (question.kind()) {
      case MULTIPLE_CHOICE -> {
        Map<String, Integer> counts = new HashMap<>();
        int omitted = 0;
        int unknown = 0;
        Set<String> known = new HashSet<>();
        for (Option option : question.options()) known.add(option.optionId());
        for (FinalizedItemResponse response : responses) {
          if (response.optionId() == null) omitted++;
          else if (known.contains(response.optionId()))
            counts.merge(response.optionId(), 1, Integer::sum);
          else unknown++;
        }
        List<Choice> choices =
            question.options().stream()
                .map(option -> new Choice(option, counts.getOrDefault(option.optionId(), 0)))
                .toList();
        yield new Distribution(choices, List.of(), omitted, unknown);
      }
      case TRUE_FALSE -> {
        List<Statement> statements = new ArrayList<>();
        for (Option option : question.options()) {
          int selectedTrue = 0;
          int selectedFalse = 0;
          for (FinalizedItemResponse response : responses) {
            Boolean value = response.statements().get(option.optionId());
            if (Boolean.TRUE.equals(value)) selectedTrue++;
            if (Boolean.FALSE.equals(value)) selectedFalse++;
          }
          statements.add(
              new Statement(
                  option,
                  selectedTrue,
                  selectedFalse,
                  responses.size() - selectedTrue - selectedFalse));
        }
        yield new Distribution(List.of(), statements, null, null);
      }
      case SHORT_ANSWER, ESSAY -> null;
    };
  }

  public enum Flag {
    SMALL_SAMPLE,
    EXTREME_SCORES,
    NO_REST_ITEMS,
    SMALL_DISCRIMINATION_SAMPLE,
    NO_SCORE_VARIATION
  }

  public enum Confidence {
    INSUFFICIENT_DATA,
    LIMITED,
    SUFFICIENT_SAMPLE
  }

  public record Result(int attemptSampleSize, List<Item> items) {
    public Result {
      items = List.copyOf(items);
    }
  }

  public record Item(
      ItemAnalysisQuestion question,
      int sampleSize,
      int discriminationSampleSize,
      Double correctRate,
      Double discrimination,
      Confidence confidence,
      List<Flag> flags,
      Distribution distribution) {}

  public record Distribution(
      List<Choice> choices,
      List<Statement> statements,
      Integer omittedCount,
      Integer unknownCount) {}

  public record Choice(Option option, int count) {}

  public record Statement(Option option, int trueCount, int falseCount, int omittedCount) {}

  private record ResponseKey(UUID attemptId, UUID questionId) {}

  private record Latest(FinalizedItemResponse response, boolean conflict) {
    Latest merge(Latest other) {
      int order = Long.compare(response.scoreVersion(), other.response.scoreVersion());
      if (order > 0) return this;
      if (order < 0) return other;
      return new Latest(response, conflict || other.conflict || !response.equals(other.response));
    }
  }

  private static final class AttemptTotal {
    private int count;
    private BigDecimal points = BigDecimal.ZERO;

    void add(BigDecimal score) {
      count++;
      points = points.add(score);
    }
  }

  /** Online Pearson correlation of the item score and the remaining points on the same attempt. */
  private static final class Correlation {
    private int count;
    private double meanItem;
    private double meanRest;
    private double itemVariance;
    private double restVariance;
    private double covariance;

    void add(double item, double rest) {
      count++;
      double itemDelta = item - meanItem;
      double restDelta = rest - meanRest;
      meanItem += itemDelta / count;
      meanRest += restDelta / count;
      itemVariance += itemDelta * (item - meanItem);
      restVariance += restDelta * (rest - meanRest);
      covariance += itemDelta * (rest - meanRest);
    }

    boolean hasVariation() {
      return itemVariance > 0 && restVariance > 0;
    }

    double value() {
      return Math.clamp(covariance / Math.sqrt(itemVariance * restVariance), -1.0, 1.0);
    }
  }
}
