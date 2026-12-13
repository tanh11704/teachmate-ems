package com.ems.teachmate.attempt.infrastructure.questionbank;

import com.ems.teachmate.attempt.application.port.out.QuestionCorrections;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.GradingKey;
import com.ems.teachmate.questionbank.application.port.in.QuestionSnapshotUseCase;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.questionbank.domain.exception.QuestionCorrectionException;
import com.ems.teachmate.questionbank.domain.exception.QuestionNotFoundException;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class QuestionbankCorrections implements QuestionCorrections {
  private final QuestionSnapshotUseCase questions;

  @Override
  public GradingKey correctionCandidate(
      TenantContext tenant, UUID publicationId, UUID questionId, int toVersion) {
    try {
      return QuestionbankGradingKeys.map(
          questions.correctionCandidate(tenant, publicationId, questionId, toVersion));
    } catch (QuestionCorrectionException failure) {
      throw rejected(failure);
    } catch (QuestionNotFoundException failure) {
      throw new AttemptException(AttemptError.REGRADE_QUESTION_NOT_FOUND, failure);
    } catch (QuestionAccessDeniedException failure) {
      throw new AttemptException(AttemptError.ASSESSMENT_ACCESS_DENIED, failure);
    }
  }

  @Override
  public void recordCorrection(
      TenantContext tenant, UUID publicationId, UUID questionId, int toVersion, String reason) {
    try {
      questions.recordCorrection(tenant, publicationId, questionId, toVersion, reason);
    } catch (QuestionCorrectionException failure) {
      throw rejected(failure);
    } catch (QuestionNotFoundException failure) {
      throw new AttemptException(AttemptError.REGRADE_QUESTION_NOT_FOUND, failure);
    } catch (QuestionAccessDeniedException failure) {
      throw new AttemptException(AttemptError.ASSESSMENT_ACCESS_DENIED, failure);
    }
  }

  private AttemptException rejected(QuestionCorrectionException failure) {
    AttemptError error =
        switch (failure.error()) {
          case VERSION_INVALID -> AttemptError.REGRADE_VERSION_INVALID;
          case KEY_INCOMPATIBLE -> AttemptError.REGRADE_KEY_INCOMPATIBLE;
          case TYPE_UNSUPPORTED -> AttemptError.REGRADE_TYPE_UNSUPPORTED;
        };
    return new AttemptException(error, failure);
  }
}
