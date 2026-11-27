package com.ems.teachmate.questionbank.application.port.in;

import com.ems.teachmate.questionbank.application.command.SaveQuestionCommand;
import com.ems.teachmate.questionbank.application.command.TransitionQuestionCommand;
import com.ems.teachmate.questionbank.application.query.QuestionAuditView;
import com.ems.teachmate.questionbank.application.query.QuestionPageView;
import com.ems.teachmate.questionbank.application.query.QuestionView;
import com.ems.teachmate.questionbank.domain.model.CognitiveLevel;
import com.ems.teachmate.questionbank.domain.model.EmpiricalDifficulty;
import com.ems.teachmate.questionbank.domain.model.QuestionExposure;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionQuality;
import com.ems.teachmate.questionbank.domain.model.QuestionVisibility;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public interface QuestionMetadataUseCase {
  void requireCreateAccess(TenantContext tenant, QuestionVisibility visibility);

  QuestionView transition(TransitionQuestionCommand command);

  void delete(TenantContext tenant, UUID questionId, int expectedVersion);

  QuestionView create(SaveQuestionCommand command);

  QuestionView update(SaveQuestionCommand command);

  QuestionView get(TenantContext tenant, UUID questionId);

  List<QuestionAuditView> audit(TenantContext tenant, UUID questionId);

  QuestionPageView search(
      TenantContext tenant,
      String query,
      String subject,
      String concept,
      UUID conceptId,
      EmpiricalDifficulty difficulty,
      CognitiveLevel cognitiveLevel,
      QuestionLifecycle lifecycle,
      QuestionQuality quality,
      QuestionExposure exposure,
      QuestionVisibility visibility,
      int page,
      int size);
}
