package com.ems.teachmate.questionbank.application.port.in;

import com.ems.teachmate.questionbank.application.command.ApplyQuestionContributionCommand;

public interface QuestionStatisticsUseCase {
  void apply(ApplyQuestionContributionCommand command);

  void reconcileAll();
}
