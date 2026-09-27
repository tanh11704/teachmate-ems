package com.ems.teachmate.questionbank.application.port.out;

import com.ems.teachmate.questionbank.domain.model.QuestionStatistics;
import java.util.Optional;
import java.util.UUID;

public interface QuestionStatisticsStore {
  Optional<QuestionStatistics> findByQuestionId(UUID questionId);
}
