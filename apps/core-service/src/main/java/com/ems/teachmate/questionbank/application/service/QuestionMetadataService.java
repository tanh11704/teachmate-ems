package com.ems.teachmate.questionbank.application.service;

import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.questionbank.application.command.SaveQuestionCommand;
import com.ems.teachmate.questionbank.application.port.in.QuestionMetadataUseCase;
import com.ems.teachmate.questionbank.application.port.out.QuestionAuditStore;
import com.ems.teachmate.questionbank.application.port.out.QuestionPage;
import com.ems.teachmate.questionbank.application.port.out.QuestionRevisionStore;
import com.ems.teachmate.questionbank.application.port.out.QuestionSearchCriteria;
import com.ems.teachmate.questionbank.application.port.out.QuestionStatisticsStore;
import com.ems.teachmate.questionbank.application.port.out.QuestionStore;
import com.ems.teachmate.questionbank.application.query.QuestionAuditView;
import com.ems.teachmate.questionbank.application.query.QuestionPageView;
import com.ems.teachmate.questionbank.application.query.QuestionView;
import com.ems.teachmate.questionbank.domain.exception.PublishedQuestionDeletionException;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.questionbank.domain.exception.QuestionHasAttemptHistoryException;
import com.ems.teachmate.questionbank.domain.exception.QuestionNotFoundException;
import com.ems.teachmate.questionbank.domain.exception.QuestionVersionConflictException;
import com.ems.teachmate.questionbank.domain.exception.UnsupportedQuestionVisibilityException;
import com.ems.teachmate.questionbank.domain.model.CognitiveLevel;
import com.ems.teachmate.questionbank.domain.model.EmpiricalDifficulty;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionExposure;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionQuality;
import com.ems.teachmate.questionbank.domain.model.QuestionVisibility;
import com.ems.teachmate.questionbank.domain.service.QuestionAnswerPolicy;
import com.ems.teachmate.questionbank.domain.service.QuestionDifficultyPolicyV1;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QuestionMetadataService implements QuestionMetadataUseCase {
  private final QuestionStore questions;
  private final AccountStore accounts;
  private final RbacStore rbac;
  private final QuestionStatisticsStore statistics;
  private final QuestionDifficultyPolicyV1 difficultyPolicy;
  private final QuestionAuditStore audit;
  private final QuestionRevisionStore revisions;
  private final QuestionHistoryRecorder history;

  public QuestionMetadataService(
      QuestionStore questions,
      AccountStore accounts,
      RbacStore rbac,
      QuestionStatisticsStore statistics,
      QuestionDifficultyPolicyV1 difficultyPolicy,
      QuestionAuditStore audit,
      QuestionRevisionStore revisions,
      QuestionHistoryRecorder history) {
    this.questions = questions;
    this.accounts = accounts;
    this.rbac = rbac;
    this.statistics = statistics;
    this.difficultyPolicy = difficultyPolicy;
    this.audit = audit;
    this.revisions = revisions;
    this.history = history;
  }

  @Override
  @Transactional
  public void delete(TenantContext tenant, UUID questionId, int expectedVersion) {
    requirePermission(tenant, "CONTENT_AUTHOR");
    Question question =
        questions
            .findForUpdate(tenant.tenantId(), questionId)
            .filter(existing -> existing.isReadableBy(tenant.accountId()))
            .orElseThrow(QuestionNotFoundException::new);
    if (!question.authorId().equals(tenant.accountId())) throw new QuestionAccessDeniedException();
    if (question.version() != expectedVersion) throw new QuestionVersionConflictException();
    if (revisions.hasPublications(tenant.tenantId(), questionId))
      throw new PublishedQuestionDeletionException();
    if (revisions.hasAttemptHistory(tenant.tenantId(), questionId))
      throw new QuestionHasAttemptHistoryException();
    history.deleted(question, tenant);
    questions.delete(question);
  }

  @Override
  @Transactional
  public QuestionView create(SaveQuestionCommand command) {
    requirePermission(command.tenant(), "CONTENT_AUTHOR");
    validateAnswer(command);
    rejectUserManagedLicensedVisibility(command.visibility());
    Instant now = Clock.systemUTC().instant();
    Question question =
        new Question(
            UUID.randomUUID(),
            command.tenant().tenantId(),
            command.tenant().accountId(),
            command.content().trim(),
            command.type(),
            command.answerItems(),
            normalizeOptional(command.shortAnswer()),
            command.shortAnswerMaxLength(),
            normalizeOptional(command.gradingGuide()),
            normalizeSubject(command.subject()),
            command.expectedTimeSeconds(),
            command.cognitiveLevel(),
            lifecycleOrDraft(command.lifecycle()),
            command.visibility() == null ? QuestionVisibility.PRIVATE : command.visibility(),
            normalizeOptional(command.source()),
            normalizeOptional(command.sourceDocument()),
            normalizeOptional(command.sourceVersion()),
            normalizeOptional(command.sourceExam()),
            normalizeOptional(command.importBatch()),
            command.sourcePage(),
            1,
            normalizeConcepts(command.concepts()),
            now,
            now);
    Question saved = questions.save(question);
    history.created(saved, command.tenant());
    return view(saved);
  }

  @Override
  @Transactional
  public QuestionView update(SaveQuestionCommand command) {
    requirePermission(command.tenant(), "CONTENT_AUTHOR");
    validateAnswer(command);
    rejectUserManagedLicensedVisibility(command.visibility());
    Question existing =
        questions
            .findForUpdate(command.tenant().tenantId(), command.questionId())
            .filter(question -> question.isReadableBy(command.tenant().accountId()))
            .orElseThrow(QuestionNotFoundException::new);
    if (!existing.authorId().equals(command.tenant().accountId())) {
      throw new QuestionAccessDeniedException();
    }
    if (command.expectedVersion() == null || command.expectedVersion() != existing.version()) {
      throw new QuestionVersionConflictException();
    }
    Question saved =
        questions.save(
            existing.updateMetadata(
                command.content().trim(),
                command.type(),
                command.answerItems(),
                normalizeOptional(command.shortAnswer()),
                command.shortAnswerMaxLength(),
                normalizeOptional(command.gradingGuide()),
                normalizeSubject(command.subject()),
                command.expectedTimeSeconds(),
                command.cognitiveLevel(),
                lifecycleOrDraft(command.lifecycle()),
                command.visibility() == null ? existing.visibility() : command.visibility(),
                normalizeOptional(command.source()),
                normalizeOptional(command.sourceDocument()),
                normalizeOptional(command.sourceVersion()),
                normalizeOptional(command.sourceExam()),
                normalizeOptional(command.importBatch()),
                command.sourcePage(),
                normalizeConcepts(command.concepts()),
                Clock.systemUTC().instant()));
    history.updated(saved, command.tenant());
    return view(saved);
  }

  @Override
  @Transactional(readOnly = true)
  public QuestionView get(TenantContext tenant, UUID questionId) {
    requirePermission(tenant, "CONTENT_READ");
    return view(find(tenant, questionId));
  }

  @Override
  @Transactional(readOnly = true)
  public List<QuestionAuditView> audit(TenantContext tenant, UUID questionId) {
    requirePermission(tenant, "CONTENT_READ");
    find(tenant, questionId);
    return audit.history(tenant.tenantId(), questionId);
  }

  @Override
  @Transactional(readOnly = true)
  public QuestionPageView search(
      TenantContext tenant,
      String query,
      String subject,
      String concept,
      EmpiricalDifficulty difficulty,
      CognitiveLevel cognitiveLevel,
      QuestionLifecycle lifecycle,
      QuestionQuality quality,
      QuestionExposure exposure,
      QuestionVisibility visibility,
      int page,
      int size) {
    requirePermission(tenant, "CONTENT_READ");
    QuestionPage result =
        questions.search(
            new QuestionSearchCriteria(
                tenant.tenantId(),
                tenant.accountId(),
                normalizeOptional(query),
                normalizeOptional(subject),
                normalizeOptional(concept),
                difficulty,
                cognitiveLevel,
                lifecycle,
                quality,
                exposure,
                visibility,
                page,
                size));
    return new QuestionPageView(
        result.items().stream().map(this::view).toList(),
        result.page(),
        result.size(),
        result.totalItems(),
        result.totalPages(),
        result.hasNext());
  }

  private Question find(TenantContext tenant, UUID questionId) {
    return questions
        .findById(tenant.tenantId(), questionId)
        .filter(question -> question.isReadableBy(tenant.accountId()))
        .orElseThrow(QuestionNotFoundException::new);
  }

  private QuestionView view(Question question) {
    String authorEmail =
        accounts
            .findById(question.authorId())
            .map(account -> account.email())
            .orElse("Tài khoản không còn tồn tại");
    return QuestionView.from(
        question,
        authorEmail,
        statistics.findByQuestionId(question.id()).orElse(null),
        difficultyPolicy);
  }

  private void requirePermission(TenantContext tenant, String permission) {
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), permission))
      throw new QuestionAccessDeniedException();
  }

  private static void validateAnswer(SaveQuestionCommand command) {
    QuestionAnswerPolicy.validate(
        command.type(),
        command.answerItems(),
        command.shortAnswer(),
        command.shortAnswerMaxLength(),
        command.gradingGuide());
  }

  private static void rejectUserManagedLicensedVisibility(QuestionVisibility visibility) {
    if (visibility == QuestionVisibility.LICENSED) {
      throw new UnsupportedQuestionVisibilityException();
    }
  }

  private static String normalizeOptional(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }

  private static String normalizeSubject(String subject) {
    return subject == null || subject.isBlank() ? "Chưa phân loại" : subject.trim();
  }

  private static QuestionLifecycle lifecycleOrDraft(QuestionLifecycle lifecycle) {
    return lifecycle == null ? QuestionLifecycle.DRAFT : lifecycle;
  }

  private static List<String> normalizeConcepts(List<String> concepts) {
    LinkedHashMap<String, String> unique = new LinkedHashMap<String, String>();
    if (concepts != null) {
      concepts.stream()
          .filter(value -> value != null && !value.isBlank())
          .map(String::trim)
          .forEach(value -> unique.putIfAbsent(value.toLowerCase(Locale.ROOT), value));
    }
    return List.copyOf(unique.values());
  }
}
