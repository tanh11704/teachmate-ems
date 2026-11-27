package com.ems.teachmate.questionbank.application.service;

import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.questionbank.application.command.SaveQuestionCommand;
import com.ems.teachmate.questionbank.application.command.TransitionQuestionCommand;
import com.ems.teachmate.questionbank.application.port.in.QuestionMetadataUseCase;
import com.ems.teachmate.questionbank.application.port.out.ConceptCatalog;
import com.ems.teachmate.questionbank.application.port.out.QuestionAuditStore;
import com.ems.teachmate.questionbank.application.port.out.QuestionPage;
import com.ems.teachmate.questionbank.application.port.out.QuestionRevisionStore;
import com.ems.teachmate.questionbank.application.port.out.QuestionSearchCriteria;
import com.ems.teachmate.questionbank.application.port.out.QuestionStatisticsStore;
import com.ems.teachmate.questionbank.application.port.out.QuestionStore;
import com.ems.teachmate.questionbank.application.query.QuestionAuditView;
import com.ems.teachmate.questionbank.application.query.QuestionConceptLabel;
import com.ems.teachmate.questionbank.application.query.QuestionPageView;
import com.ems.teachmate.questionbank.application.query.QuestionView;
import com.ems.teachmate.questionbank.domain.exception.InvalidQuestionTransitionException;
import com.ems.teachmate.questionbank.domain.exception.PlatformVisibilityForbiddenException;
import com.ems.teachmate.questionbank.domain.exception.PublishedQuestionDeletionException;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.questionbank.domain.exception.QuestionHasAttemptHistoryException;
import com.ems.teachmate.questionbank.domain.exception.QuestionLifecycleConflictException;
import com.ems.teachmate.questionbank.domain.exception.QuestionMetadataIncompleteException;
import com.ems.teachmate.questionbank.domain.exception.QuestionNotFoundException;
import com.ems.teachmate.questionbank.domain.exception.QuestionVersionConflictException;
import com.ems.teachmate.questionbank.domain.exception.UnsupportedQuestionVisibilityException;
import com.ems.teachmate.questionbank.domain.model.CognitiveLevel;
import com.ems.teachmate.questionbank.domain.model.EmpiricalDifficulty;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionConceptMapping;
import com.ems.teachmate.questionbank.domain.model.QuestionExposure;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionQuality;
import com.ems.teachmate.questionbank.domain.model.QuestionVisibility;
import com.ems.teachmate.questionbank.domain.service.QuestionAnswerPolicy;
import com.ems.teachmate.questionbank.domain.service.QuestionDifficultyPolicyV1;
import com.ems.teachmate.questionbank.domain.service.QuestionLifecyclePolicy;
import com.ems.teachmate.questionbank.domain.service.QuestionReadinessPolicy;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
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
  private final QuestionConceptSelector conceptSelector;
  private final ConceptCatalog conceptCatalog;

  public QuestionMetadataService(
      QuestionStore questions,
      AccountStore accounts,
      RbacStore rbac,
      QuestionStatisticsStore statistics,
      QuestionDifficultyPolicyV1 difficultyPolicy,
      QuestionAuditStore audit,
      QuestionRevisionStore revisions,
      QuestionHistoryRecorder history,
      QuestionConceptSelector conceptSelector,
      ConceptCatalog conceptCatalog) {
    this.questions = questions;
    this.accounts = accounts;
    this.rbac = rbac;
    this.statistics = statistics;
    this.difficultyPolicy = difficultyPolicy;
    this.audit = audit;
    this.revisions = revisions;
    this.history = history;
    this.conceptSelector = conceptSelector;
    this.conceptCatalog = conceptCatalog;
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
    if (isReadOnly(question)) throw new QuestionLifecycleConflictException();
    history.deleted(question, tenant);
    questions.delete(question);
  }

  @Override
  @Transactional
  public QuestionView create(SaveQuestionCommand command) {
    requirePermission(command.tenant(), "CONTENT_AUTHOR");
    validateAnswer(command);
    rejectUnauthorizedVisibility(command.tenant(), command.visibility());
    QuestionConceptSelector.Selection concepts = conceptSelector.select(command, null);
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
            QuestionLifecycle.DRAFT,
            command.visibility() == null ? QuestionVisibility.PRIVATE : command.visibility(),
            normalizeOptional(command.source()),
            normalizeOptional(command.sourceDocument()),
            normalizeOptional(command.sourceVersion()),
            normalizeOptional(command.sourceExam()),
            normalizeOptional(command.importBatch()),
            command.sourcePage(),
            1,
            concepts.legacyTags(),
            concepts.mappings(),
            now,
            now);
    Question saved = questions.save(question);
    history.created(saved, command.tenant());
    return view(command.tenant(), saved);
  }

  @Override
  @Transactional
  public QuestionView update(SaveQuestionCommand command) {
    requirePermission(command.tenant(), "CONTENT_AUTHOR");
    validateAnswer(command);
    rejectUnauthorizedVisibility(command.tenant(), command.visibility());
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
    QuestionVisibility visibility =
        command.visibility() == null ? existing.visibility() : command.visibility();
    rejectUnauthorizedVisibility(command.tenant(), visibility);
    if (isReadOnly(existing)
        || (existing.lifecycle() != QuestionLifecycle.DRAFT
            && existing.visibility() != visibility)) {
      throw new QuestionLifecycleConflictException();
    }
    QuestionConceptSelector.Selection concepts = conceptSelector.select(command, existing);
    Question updated =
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
            command.visibility() == null ? existing.visibility() : command.visibility(),
            normalizeOptional(command.source()),
            normalizeOptional(command.sourceDocument()),
            normalizeOptional(command.sourceVersion()),
            normalizeOptional(command.sourceExam()),
            normalizeOptional(command.importBatch()),
            command.sourcePage(),
            concepts.legacyTags(),
            concepts.mappings(),
            Clock.systemUTC().instant());
    if (existing.lifecycle() == QuestionLifecycle.READY) requireMetadata(updated);
    Question saved = questions.save(updated);
    history.updated(saved, command.tenant());
    return view(command.tenant(), saved);
  }

  @Override
  @Transactional(readOnly = true)
  public QuestionView get(TenantContext tenant, UUID questionId) {
    requirePermission(tenant, "CONTENT_READ");
    return view(tenant, find(tenant, questionId));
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
      UUID conceptId,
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
                conceptId,
                difficulty,
                cognitiveLevel,
                lifecycle,
                quality,
                exposure,
                visibility,
                page,
                size));
    Map<UUID, QuestionConceptLabel> labels = conceptLabels(tenant, result.items());
    return new QuestionPageView(
        result.items().stream().map(question -> view(question, labels)).toList(),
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

  private QuestionView view(TenantContext tenant, Question question) {
    return view(question, conceptLabels(tenant, List.of(question)));
  }

  /** One lookup for every mapped concept of the given questions, so pages avoid N+1 calls. */
  private Map<UUID, QuestionConceptLabel> conceptLabels(
      TenantContext tenant, List<Question> items) {
    List<UUID> conceptIds =
        items.stream()
            .flatMap(question -> question.conceptMappings().stream())
            .map(QuestionConceptMapping::conceptId)
            .distinct()
            .toList();
    return conceptIds.isEmpty() ? Map.of() : conceptCatalog.labels(tenant, conceptIds);
  }

  private QuestionView view(Question question, Map<UUID, QuestionConceptLabel> conceptLabels) {
    String authorEmail =
        accounts
            .findById(question.authorId())
            .map(account -> account.email())
            .orElse("Tài khoản không còn tồn tại");
    return QuestionView.from(
        question,
        authorEmail,
        statistics.findByQuestionId(question.id()).orElse(null),
        difficultyPolicy,
        conceptLabels);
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

  @Override
  @Transactional(readOnly = true)
  public void requireCreateAccess(TenantContext tenant, QuestionVisibility visibility) {
    requirePermission(tenant, "CONTENT_AUTHOR");
    rejectUnauthorizedVisibility(tenant, visibility);
  }

  private void rejectUnauthorizedVisibility(TenantContext tenant, QuestionVisibility visibility) {
    if (visibility == QuestionVisibility.PLATFORM
        && !rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_PUBLISH")) {
      throw new PlatformVisibilityForbiddenException();
    }
    if (visibility == QuestionVisibility.LICENSED) {
      throw new UnsupportedQuestionVisibilityException();
    }
  }

  private static String normalizeOptional(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }

  private static String normalizeSubject(String subject) {
    return subject == null || subject.isBlank()
        ? QuestionReadinessPolicy.UNCLASSIFIED_SUBJECT
        : subject.trim();
  }

  @Override
  @Transactional
  public QuestionView transition(TransitionQuestionCommand command) {
    TenantContext tenant = command.tenant();
    requirePermission(tenant, "CONTENT_READ");
    Question existing =
        questions
            .findForUpdate(tenant.tenantId(), command.questionId())
            .filter(question -> question.isReadableBy(tenant.accountId()))
            .orElseThrow(QuestionNotFoundException::new);
    if (command.expectedVersion() == null || command.expectedVersion() != existing.version())
      throw new QuestionVersionConflictException();
    QuestionLifecycle target = command.targetLifecycle();
    if (!QuestionLifecyclePolicy.allows(existing.visibility(), existing.lifecycle(), target))
      throw new InvalidQuestionTransitionException(existing.lifecycle(), target);
    if (existing.visibility() == QuestionVisibility.PRIVATE) {
      requireAuthor(tenant, existing);
    } else if (existing.lifecycle() == QuestionLifecycle.DRAFT) {
      requireAuthor(tenant, existing);
      if (existing.visibility() == QuestionVisibility.PLATFORM)
        requirePermission(tenant, "CONTENT_PUBLISH");
    } else if (existing.lifecycle() == QuestionLifecycle.REVIEW) {
      requirePermission(tenant, "CONTENT_REVIEW");
      if (target == QuestionLifecycle.APPROVED
          && existing.visibility() == QuestionVisibility.PLATFORM
          && existing.authorId().equals(tenant.accountId()))
        throw new QuestionAccessDeniedException();
    } else {
      requirePermission(
          tenant,
          existing.visibility() == QuestionVisibility.ORGANIZATION
              ? "CONTENT_REVIEW"
              : "CONTENT_PUBLISH");
    }
    if (target == QuestionLifecycle.READY || target == QuestionLifecycle.REVIEW)
      requireMetadata(existing);
    Question saved = questions.save(existing.transitionTo(target, Clock.systemUTC().instant()));
    history.transitioned(saved, tenant, existing.lifecycle());
    return view(command.tenant(), saved);
  }

  private static boolean isReadOnly(Question question) {
    return question.lifecycle() == QuestionLifecycle.ARCHIVED
        || (question.visibility() != QuestionVisibility.PRIVATE
            && (question.lifecycle() == QuestionLifecycle.REVIEW
                || question.lifecycle() == QuestionLifecycle.APPROVED));
  }

  private void requireAuthor(TenantContext tenant, Question question) {
    requirePermission(tenant, "CONTENT_AUTHOR");
    if (!question.authorId().equals(tenant.accountId())) throw new QuestionAccessDeniedException();
  }

  private static void requireMetadata(Question question) {
    List<String> missing = QuestionReadinessPolicy.missingFields(question);
    if (!missing.isEmpty()) throw new QuestionMetadataIncompleteException(missing);
  }
}
