package com.ems.teachmate.questionbank.application.port.out;

import com.ems.teachmate.questionbank.application.command.ApplyQuestionContributionCommand;

public interface QuestionStatisticsProjection {
  void apply(ApplyQuestionContributionCommand command);

  void applyWithoutRebuildingHistory(ApplyQuestionContributionCommand command);

  void rebuildAll();
}
