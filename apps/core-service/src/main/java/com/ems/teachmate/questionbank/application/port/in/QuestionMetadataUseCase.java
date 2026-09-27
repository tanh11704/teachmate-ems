package com.ems.teachmate.questionbank.application.port.in;

import com.ems.teachmate.questionbank.application.command.SaveQuestionCommand;
import com.ems.teachmate.questionbank.application.query.QuestionPageView;
import com.ems.teachmate.questionbank.application.query.QuestionView;
import com.ems.teachmate.questionbank.domain.model.CognitiveLevel;
import com.ems.teachmate.questionbank.domain.model.EmpiricalDifficulty;
import com.ems.teachmate.questionbank.domain.model.QuestionExposure;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionQuality;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface QuestionMetadataUseCase {
  QuestionView create(SaveQuestionCommand command);

  QuestionView update(SaveQuestionCommand command);

  QuestionView get(TenantContext tenant, UUID questionId);

  QuestionPageView search(
      TenantContext tenant,
      String query,
      String subject,
      String concept,
      EmpiricalDifficulty difficulty,
      CognitiveLevel cognitiveLevel,
      QuestionLifecycle lifecycle,
      QuestionQuality quality,
      QuestionExposure exposure,
      int page,
      int size);
}
