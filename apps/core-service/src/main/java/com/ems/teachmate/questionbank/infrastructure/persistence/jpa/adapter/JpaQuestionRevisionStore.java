package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.questionbank.application.port.out.QuestionRevisionStore;
import com.ems.teachmate.questionbank.domain.exception.QuestionVersionConflictException;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.*;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository.*;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
@RequiredArgsConstructor
class JpaQuestionRevisionStore implements QuestionRevisionStore {
  private final JpaQuestionRevisionRepository revisions;
  private final JpaQuestionPublicationRepository publications;
  private final JpaQuestionAttemptUsageRepository usages;
  private final ObjectMapper json;

  @Override
  public void append(Question question) {
    QuestionRevisionEntity revision = new QuestionRevisionEntity();
    revision.setWorkspaceId(question.workspaceId());
    revision.setQuestionId(question.id());
    revision.setVersion(question.version());
    revision.setSnapshot(json.writeValueAsString(question));
    revisions.saveAndFlush(revision);
  }

  public Optional<Question> find(UUID workspaceId, UUID questionId, int version) {
    return revisions
        .findById(new QuestionRevisionEntity.Key(workspaceId, questionId, version))
        .map(entity -> json.readValue(entity.getSnapshot(), Question.class));
  }

  public Optional<Question> published(UUID workspaceId, UUID assessmentId, UUID questionId) {
    return publications
        .findById(new QuestionPublicationEntity.Key(workspaceId, assessmentId, questionId))
        .flatMap(entity -> find(workspaceId, questionId, entity.getVersion()));
  }

  public void pin(UUID workspaceId, UUID assessmentId, UUID questionId, int version) {
    publications.insertIfAbsent(workspaceId, assessmentId, questionId, version);
    QuestionPublicationEntity pinned =
        publications
            .findById(new QuestionPublicationEntity.Key(workspaceId, assessmentId, questionId))
            .orElseThrow(QuestionVersionConflictException::new);
    if (pinned.getVersion() != version) throw new QuestionVersionConflictException();
  }

  public void recordAttempt(UUID workspaceId, UUID assessmentId, UUID attemptId, UUID questionId) {
    usages.insertIfAbsent(workspaceId, assessmentId, attemptId, questionId);
    QuestionAttemptUsageEntity usage =
        usages
            .findById(new QuestionAttemptUsageEntity.Key(workspaceId, attemptId, questionId))
            .orElseThrow(QuestionVersionConflictException::new);
    if (!usage.getAssessmentId().equals(assessmentId)) throw new QuestionVersionConflictException();
  }
}
