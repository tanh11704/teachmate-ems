package com.ems.teachmate.questionbank.application.port.out;

import com.ems.teachmate.questionbank.application.query.QuestionConceptLabel;
import com.ems.teachmate.questionbank.application.query.QuestionRevisionConcept;
import com.ems.teachmate.questionbank.application.query.QuestionUsagePage;
import com.ems.teachmate.questionbank.application.query.QuestionVersionRef;
import com.ems.teachmate.questionbank.domain.model.Question;
import java.time.Instant;
import java.util.*;

public interface QuestionRevisionStore {
  long countPublications(UUID workspaceId, UUID questionId, int version);

  boolean hasAttemptHistory(UUID workspaceId, UUID questionId);

  boolean hasPublications(UUID workspaceId, UUID questionId);

  QuestionUsagePage usageForAssessment(
      UUID workspaceId, UUID assessmentId, UUID questionId, int version, int page, int size);

  QuestionUsagePage usage(UUID workspaceId, UUID questionId, int version, int page, int size);

  void append(Question question, Map<UUID, QuestionConceptLabel> labels);

  List<QuestionRevisionConcept> concepts(UUID workspaceId, UUID questionId, int version);

  Map<QuestionVersionRef, List<QuestionRevisionConcept>> publishedConcepts(
      UUID workspaceId, UUID publicationId, Collection<QuestionVersionRef> refs);

  Optional<Question> find(UUID workspaceId, UUID questionId, int version);

  Optional<Question> published(UUID workspaceId, UUID assessmentId, UUID questionId);

  void recordCorrection(
      UUID workspaceId,
      UUID publicationId,
      UUID questionId,
      int fromVersion,
      int toVersion,
      String reason,
      UUID actorId,
      Instant correctedAt,
      String correlationId);

  Optional<Question> correction(
      UUID workspaceId, UUID publicationId, UUID questionId, Integer version);

  Map<UUID, Question> publishedSnapshots(
      UUID workspaceId, UUID publicationId, Collection<UUID> questionIds);

  void pin(UUID workspaceId, UUID assessmentId, UUID questionId, int version);

  void recordAttempt(UUID workspaceId, UUID assessmentId, UUID attemptId, UUID questionId);
}
