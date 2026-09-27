package com.ems.teachmate.questionbank.application.service;

import com.ems.teachmate.questionbank.application.command.ApplyQuestionContributionCommand;
import com.ems.teachmate.questionbank.application.port.in.QuestionStatisticsUseCase;
import com.ems.teachmate.questionbank.application.port.out.QuestionStatisticsProjection;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class QuestionStatisticsService implements QuestionStatisticsUseCase {
  private final QuestionStatisticsProjection projection;

  @Override
  public void apply(ApplyQuestionContributionCommand command) {
    projection.apply(command);
  }

  @Override
  public void reconcileAll() {
    projection.rebuildAll();
  }
}
