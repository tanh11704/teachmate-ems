package com.ems.teachmate.questionbank.application.service;

import com.ems.teachmate.questionbank.application.port.in.GetQuestionUsageStatistics;
import com.ems.teachmate.questionbank.application.port.in.QuestionSnapshotUseCase;
import com.ems.teachmate.questionbank.application.port.out.QuestionRevisionStore;
import com.ems.teachmate.questionbank.application.port.out.QuestionUsageFacts;
import com.ems.teachmate.questionbank.application.port.out.QuestionUsageFacts.Counts;
import com.ems.teachmate.questionbank.application.query.QuestionVersionRef;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class QuestionUsageStatisticsService implements GetQuestionUsageStatistics {
  private final QuestionSnapshotUseCase snapshots;
  private final QuestionRevisionStore revisions;
  private final QuestionUsageFacts attempts;

  @Override
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Statistics get(TenantContext tenant, UUID questionId, int version) {
    snapshots.revision(tenant, questionId, version);
    long releases = revisions.countPublications(tenant.tenantId(), questionId, version);
    Counts facts = attempts.count(tenant.tenantId(), new QuestionVersionRef(questionId, version));
    return new Statistics(releases, facts.exposureCount(), facts.answeredCount());
  }
}
