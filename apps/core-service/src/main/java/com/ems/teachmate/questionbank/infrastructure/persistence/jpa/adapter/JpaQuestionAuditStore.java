package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.questionbank.application.port.out.QuestionAuditStore;
import com.ems.teachmate.questionbank.application.query.QuestionAuditView;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionAuditEntity;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository.JpaQuestionAuditRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaQuestionAuditStore implements QuestionAuditStore {
  private static final String NO_ACTIVE_MEMBERSHIP = "NO_ACTIVE_MEMBERSHIP";
  private final JpaQuestionAuditRepository repository;

  @Override
  public void append(Question question, UUID actorId, String action) {
    repository.save(entry(question, actorId, action));
  }

  @Override
  public void appendTransition(Question question, UUID actorId, QuestionLifecycle from) {
    repository.save(transition(question, actorId, from));
  }

  @Override
  public void appendHandoverArchive(
      Question question, UUID actorId, QuestionLifecycle from, String reason) {
    QuestionAuditEntity entry = transition(question, actorId, from);
    entry.setReason(reason);
    entry.setAuthorMembershipState(NO_ACTIVE_MEMBERSHIP);
    repository.save(entry);
  }

  @Override
  public void appendOwnershipTransfer(
      Question question, UUID actorId, UUID previousAuthorId, String reason) {
    QuestionAuditEntity entry = entry(question, actorId, "OWNERSHIP_TRANSFERRED");
    entry.setPreviousAuthorId(previousAuthorId);
    entry.setNewAuthorId(question.authorId());
    entry.setReason(reason);
    entry.setAuthorMembershipState(NO_ACTIVE_MEMBERSHIP);
    repository.save(entry);
  }

  private QuestionAuditEntity transition(Question question, UUID actorId, QuestionLifecycle from) {
    QuestionAuditEntity entry = entry(question, actorId, "TRANSITIONED");
    entry.setFromLifecycle(from);
    entry.setToLifecycle(question.lifecycle());
    return entry;
  }

  private QuestionAuditEntity entry(Question question, UUID actorId, String action) {
    QuestionAuditEntity entry = new QuestionAuditEntity();
    entry.setId(UUID.randomUUID());
    entry.setQuestionId(question.id());
    entry.setWorkspaceId(question.workspaceId());
    entry.setActorId(actorId);
    entry.setAction(action);
    entry.setVersion(question.version());
    entry.setLifecycle(question.lifecycle());
    entry.setVisibility(question.visibility());
    entry.setSource(question.source());
    entry.setSourceDocument(question.sourceDocument());
    entry.setSourceVersion(question.sourceVersion());
    entry.setSourceExam(question.sourceExam());
    entry.setImportBatch(question.importBatch());
    entry.setSourcePage(question.sourcePage());
    entry.setOccurredAt(question.updatedAt());
    return entry;
  }

  @Override
  public List<QuestionAuditView> history(UUID workspaceId, UUID questionId) {
    return repository
        .findByWorkspaceIdAndQuestionIdOrderByVersionDesc(workspaceId, questionId)
        .stream()
        .map(
            entry ->
                new QuestionAuditView(
                    entry.getActorId(),
                    entry.getAction(),
                    entry.getVersion(),
                    entry.getVisibility(),
                    entry.getSource(),
                    entry.getSourceDocument(),
                    entry.getSourceVersion(),
                    entry.getSourceExam(),
                    entry.getImportBatch(),
                    entry.getSourcePage(),
                    entry.getOccurredAt(),
                    entry.getLifecycle(),
                    entry.getFromLifecycle(),
                    entry.getToLifecycle(),
                    entry.getPreviousAuthorId(),
                    entry.getNewAuthorId(),
                    entry.getReason(),
                    entry.getAuthorMembershipState()))
        .toList();
  }
}
