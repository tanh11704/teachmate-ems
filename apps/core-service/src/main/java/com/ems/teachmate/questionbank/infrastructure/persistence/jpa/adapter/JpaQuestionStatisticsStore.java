package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.questionbank.application.port.out.QuestionStatisticsStore;
import com.ems.teachmate.questionbank.domain.model.QuestionStatistics;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionStatisticsEntity;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository.JpaQuestionStatisticsRepository;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaQuestionStatisticsStore implements QuestionStatisticsStore {
  private final JpaQuestionStatisticsRepository repository;

  @Override
  public Optional<QuestionStatistics> findByQuestionId(UUID questionId) {
    return repository.findById(questionId).map(JpaQuestionStatisticsStore::toDomain);
  }

  private static QuestionStatistics toDomain(QuestionStatisticsEntity entity) {
    return new QuestionStatistics(
        entity.getQuestionId(),
        entity.getSampleSize(),
        entity.getCorrectCount(),
        entity.getCorrectRate(),
        entity.getDifficultyIndex(),
        entity.getUpdatedAt());
  }
}
