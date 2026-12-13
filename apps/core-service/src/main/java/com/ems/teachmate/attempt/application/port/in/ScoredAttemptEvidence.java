package com.ems.teachmate.attempt.application.port.in;

import com.ems.teachmate.assessment.domain.model.AssessmentType;
import com.ems.teachmate.attempt.domain.model.ItemOutcome;
import com.ems.teachmate.attempt.domain.model.ScoringStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Trusted event consumer boundary. Carries scores and pinned concept labels without answers. */
public interface ScoredAttemptEvidence {
  Optional<Evidence> load(UUID workspaceId, UUID attemptId, int scoreVersion, String correlationId);

  List<ScoredRef> scoredAfter(ScoredRef after, int limit);

  record ScoredRef(UUID workspaceId, UUID attemptId, int scoreVersion, Instant scoredAt) {}

  record Evidence(
      UUID workspaceId,
      UUID attemptId,
      UUID studentId,
      UUID assignmentId,
      UUID assessmentId,
      UUID publicationId,
      UUID classroomId,
      String assignmentKind,
      AssessmentType type,
      int scoreVersion,
      ScoringStatus status,
      Instant submittedAt,
      Instant scoredAt,
      List<Item> items) {
    public Evidence {
      items = List.copyOf(items);
    }
  }

  record Item(
      UUID questionId,
      int questionVersion,
      ItemOutcome outcome,
      boolean answered,
      BigDecimal score,
      BigDecimal maxScore,
      List<Concept> concepts) {
    public Item {
      concepts = List.copyOf(concepts);
    }
  }

  record Concept(UUID conceptId, String name, String subjectName, boolean primary) {}
}
