package com.ems.teachmate.questionbank.application.query;

import com.ems.teachmate.questionbank.domain.model.AnswerItem;
import com.ems.teachmate.questionbank.domain.model.CognitiveLevel;
import com.ems.teachmate.questionbank.domain.model.EmpiricalDifficulty;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionExposure;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionQuality;
import com.ems.teachmate.questionbank.domain.model.QuestionStatistics;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.questionbank.domain.model.QuestionVisibility;
import com.ems.teachmate.questionbank.domain.service.QuestionDifficultyPolicyV1;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record QuestionView(
    UUID id,
    UUID workspaceId,
    UUID authorId,
    String authorEmail,
    String content,
    QuestionType type,
    List<AnswerItem> answerItems,
    String shortAnswer,
    Integer shortAnswerMaxLength,
    String gradingGuide,
    String subject,
    int expectedTimeSeconds,
    CognitiveLevel cognitiveLevel,
    QuestionLifecycle lifecycle,
    QuestionQuality quality,
    QuestionExposure exposure,
    QuestionVisibility visibility,
    String source,
    String sourceDocument,
    String sourceVersion,
    String sourceExam,
    String importBatch,
    Integer sourcePage,
    int version,
    List<String> concepts,
    StatisticsView statistics,
    Instant createdAt,
    Instant updatedAt) {
  public static QuestionView from(
      Question question,
      String authorEmail,
      QuestionStatistics statistics,
      QuestionDifficultyPolicyV1 policy) {
    return new QuestionView(
        question.id(),
        question.workspaceId(),
        question.authorId(),
        authorEmail,
        question.content(),
        question.type(),
        question.answerItems(),
        question.shortAnswer(),
        question.shortAnswerMaxLength(),
        question.gradingGuide(),
        question.subject(),
        question.expectedTimeSeconds(),
        question.cognitiveLevel(),
        question.lifecycle(),
        statistics == null || statistics.sampleSize() < policy.minSampleSize()
            ? QuestionQuality.INSUFFICIENT_DATA
            : QuestionQuality.SUFFICIENT_SAMPLE,
        statistics == null || statistics.sampleSize() == 0
            ? QuestionExposure.UNUSED
            : QuestionExposure.USED,
        question.visibility(),
        question.source(),
        question.sourceDocument(),
        question.sourceVersion(),
        question.sourceExam(),
        question.importBatch(),
        question.sourcePage(),
        question.version(),
        question.concepts(),
        StatisticsView.from(statistics, policy),
        question.createdAt(),
        question.updatedAt());
  }

  public record StatisticsView(
      long sampleSize,
      long correctCount,
      Double correctRate,
      Double difficultyIndex,
      EmpiricalDifficulty difficulty,
      Instant updatedAt) {
    static StatisticsView from(QuestionStatistics statistics, QuestionDifficultyPolicyV1 policy) {
      if (statistics == null) {
        return new StatisticsView(0, 0, null, null, EmpiricalDifficulty.INSUFFICIENT_DATA, null);
      }
      return new StatisticsView(
          statistics.sampleSize(),
          statistics.correctCount(),
          statistics.correctRate(),
          statistics.difficultyIndex(),
          policy.classify(statistics.sampleSize(), statistics.correctRate()),
          statistics.updatedAt());
    }
  }
}
