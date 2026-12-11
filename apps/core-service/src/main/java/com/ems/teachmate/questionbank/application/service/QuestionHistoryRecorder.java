package com.ems.teachmate.questionbank.application.service;

import com.ems.teachmate.questionbank.application.port.out.ConceptCatalog;
import com.ems.teachmate.questionbank.application.port.out.QuestionAuditStore;
import com.ems.teachmate.questionbank.application.port.out.QuestionDeletionStore;
import com.ems.teachmate.questionbank.application.port.out.QuestionRevisionStore;
import com.ems.teachmate.questionbank.application.query.QuestionDeletionRecord;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionConceptMapping;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class QuestionHistoryRecorder {
  private final QuestionRevisionStore revisions;
  private final QuestionAuditStore audit;
  private final QuestionDeletionStore deletions;
  private final ConceptCatalog concepts;

  public void created(Question question, TenantContext tenant) {
    saved(question, tenant, "CREATED");
  }

  public void updated(Question question, TenantContext tenant) {
    saved(question, tenant, "UPDATED");
  }

  public void transitioned(
      Question question, TenantContext tenant, QuestionLifecycle from, String handoverReason) {
    appendRevision(question, tenant);
    if (handoverReason == null) audit.appendTransition(question, tenant.accountId(), from);
    else audit.appendHandoverArchive(question, tenant.accountId(), from, handoverReason);
  }

  public void ownershipTransferred(
      Question question, TenantContext tenant, UUID previousAuthorId, String reason) {
    appendRevision(question, tenant);
    audit.appendOwnershipTransfer(question, tenant.accountId(), previousAuthorId, reason);
  }

  private void saved(Question question, TenantContext tenant, String action) {
    appendRevision(question, tenant);
    audit.append(question, tenant.accountId(), action);
  }

  public void deleted(Question question, TenantContext tenant) {
    deletions.append(
        new QuestionDeletionRecord(
            question.id(),
            question.workspaceId(),
            tenant.accountId(),
            Clock.systemUTC().instant(),
            question.version(),
            tenant.correlationId()));
  }

  private void appendRevision(Question question, TenantContext tenant) {
    List<UUID> ids =
        question.conceptMappings().stream().map(QuestionConceptMapping::conceptId).toList();
    revisions.append(question, ids.isEmpty() ? Map.of() : concepts.labels(tenant, ids));
  }
}
