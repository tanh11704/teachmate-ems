package com.ems.teachmate.questionbank.application.service;

import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.questionbank.application.port.in.ConceptSuggestionUseCase;
import com.ems.teachmate.questionbank.application.port.out.ConceptCatalog;
import com.ems.teachmate.questionbank.application.port.out.ConceptSuggester;
import com.ems.teachmate.questionbank.application.port.out.ConceptSuggester.ConceptOption;
import com.ems.teachmate.questionbank.application.port.out.ConceptSuggester.ScoredConcept;
import com.ems.teachmate.questionbank.application.port.out.ConceptSuggestionStore;
import com.ems.teachmate.questionbank.application.port.out.QuestionImportStore;
import com.ems.teachmate.questionbank.application.query.ConceptSuggestionQueueView;
import com.ems.teachmate.questionbank.application.query.ConceptSuggestionQueueView.CandidateItem;
import com.ems.teachmate.questionbank.application.query.ConceptSuggestionQueueView.Mapping;
import com.ems.teachmate.questionbank.application.query.QuestionConceptLabel;
import com.ems.teachmate.questionbank.domain.exception.InvalidQuestionConceptSelectionException;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.questionbank.domain.exception.QuestionImportConflictException;
import com.ems.teachmate.questionbank.domain.exception.QuestionNotFoundException;
import com.ems.teachmate.questionbank.domain.model.CandidateStatus;
import com.ems.teachmate.questionbank.domain.model.ConceptSuggestion;
import com.ems.teachmate.questionbank.domain.model.ExtractedQuestion;
import com.ems.teachmate.questionbank.domain.model.ImportStatus;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionImport;
import com.ems.teachmate.questionbank.domain.model.ReviewMode;
import com.ems.teachmate.questionbank.domain.model.SuggestionOrigin;
import com.ems.teachmate.questionbank.domain.model.SuggestionStatus;
import com.ems.teachmate.questionbank.domain.service.ConceptSuggestionPolicy;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

public class ConceptSuggestionService implements ConceptSuggestionUseCase {
  private static final Comparator<ConceptSuggestion> BY_CONFIDENCE =
      Comparator.comparing(
              ConceptSuggestion::confidence, Comparator.nullsLast(Comparator.reverseOrder()))
          .thenComparing(ConceptSuggestion::conceptId);

  private final RbacStore rbac;
  private final QuestionImportStore imports;
  private final ConceptSuggestionStore suggestions;
  private final ConceptCatalog catalog;
  private final ConceptSuggester suggester;
  private final double threshold;
  private final int maxPerCandidate;

  public ConceptSuggestionService(
      RbacStore rbac,
      QuestionImportStore imports,
      ConceptSuggestionStore suggestions,
      ConceptCatalog catalog,
      ConceptSuggester suggester,
      double threshold,
      int maxPerCandidate) {
    this.rbac = rbac;
    this.imports = imports;
    this.suggestions = suggestions;
    this.catalog = catalog;
    this.suggester = suggester;
    this.threshold = threshold;
    this.maxPerCandidate = maxPerCandidate;
  }

  @Override
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public ConceptSuggestionQueueView queue(TenantContext tenant, UUID importId) {
    // PostgreSQL forbids FOR UPDATE in a read-only transaction. Read both tables from one snapshot.
    return view(tenant, load(tenant, importId, false));
  }

  @Override
  @Transactional
  public ConceptSuggestionQueueView generate(
      TenantContext tenant, UUID importId, UUID subjectId, boolean platform) {
    QuestionImport batch = load(tenant, importId, true);
    List<ConceptOption> options = catalog.subjectConcepts(tenant, subjectId, platform);
    Set<UUID> optionIds =
        options.stream().map(ConceptOption::conceptId).collect(Collectors.toSet());
    Map<Integer, List<ConceptSuggestion>> existing = activeByCandidate(batch);
    List<ConceptSuggestion> retired = new ArrayList<>();
    List<ConceptSuggestion> generated = new ArrayList<>();
    String modelVersion = suggester.modelVersion();
    Instant now = Instant.now();
    for (int index = 0; index < batch.candidates().size(); index++) {
      ExtractedQuestion candidate = batch.candidates().get(index);
      List<ConceptSuggestion> rows = existing.getOrDefault(index, List.of());
      if (candidate.status() != CandidateStatus.PENDING || ConceptSuggestionPolicy.isLocked(rows))
        continue;
      rows.stream().map(ConceptSuggestion::superseded).forEach(retired::add);

      Set<UUID> seen = new HashSet<>();
      List<ScoredConcept> scores =
          suggester.suggest(candidate.content(), options).stream()
              .filter(
                  score ->
                      optionIds.contains(score.conceptId())
                          && score.confidence() >= 0
                          && score.confidence() <= 1)
              .sorted(
                  Comparator.comparingDouble(ScoredConcept::confidence)
                      .reversed()
                      .thenComparing(ScoredConcept::conceptId))
              .filter(score -> seen.add(score.conceptId()))
              .limit(maxPerCandidate)
              .toList();
      for (ScoredConcept score : scores) {
        generated.add(
            new ConceptSuggestion(
                UUID.randomUUID(),
                tenant.tenantId(),
                importId,
                index,
                score.conceptId(),
                subjectId,
                SuggestionOrigin.AI,
                Math.round(score.confidence() * 1000) / 1000.0,
                modelVersion,
                SuggestionStatus.SUGGESTED,
                false,
                null,
                null,
                null,
                now));
      }
    }
    if (!retired.isEmpty()) suggestions.saveAll(retired);
    if (!generated.isEmpty()) suggestions.saveAll(generated);
    return view(tenant, batch);
  }

  @Override
  @Transactional
  public ConfirmConceptSuggestionsResult confirm(
      TenantContext tenant, UUID importId, List<UUID> suggestionIds) {
    QuestionImport batch = load(tenant, importId, true);
    if (suggestionIds == null
        || suggestionIds.isEmpty()
        || suggestionIds.size() > MAX_CONFIRMATION_IDS
        || suggestionIds.stream().anyMatch(Objects::isNull)
        || new HashSet<>(suggestionIds).size() != suggestionIds.size()) {
      throw new InvalidQuestionConceptSelectionException(List.of("/suggestionIds"));
    }
    Map<UUID, ConceptSuggestion> requested =
        suggestions.findByIds(tenant.tenantId(), importId, suggestionIds).stream()
            .collect(Collectors.toMap(ConceptSuggestion::id, Function.identity()));
    Map<Integer, List<ConceptSuggestion>> active = activeByCandidate(batch);
    Map<UUID, ConfirmationResult> outcomes = new LinkedHashMap<>();
    List<ConceptSuggestion> eligible = new ArrayList<>();
    for (UUID id : suggestionIds) {
      ConceptSuggestion row = requested.get(id);
      if (row == null) {
        outcomes.put(id, ConfirmationResult.NOT_FOUND);
      } else if (!pending(batch, row.candidateIndex())) {
        outcomes.put(id, ConfirmationResult.SKIPPED_NOT_PENDING);
      } else if (ConceptSuggestionPolicy.isLocked(
          active.getOrDefault(row.candidateIndex(), List.of()))) {
        outcomes.put(id, ConfirmationResult.SKIPPED_LOCKED);
      } else if (row.status() != SuggestionStatus.SUGGESTED) {
        outcomes.put(id, ConfirmationResult.SKIPPED_NOT_PENDING);
      } else if (!ConceptSuggestionPolicy.isHighConfidence(row, threshold)) {
        outcomes.put(id, ConfirmationResult.SKIPPED_LOW_CONFIDENCE);
      } else {
        eligible.add(row);
      }
    }
    List<UUID> eligibleIds =
        eligible.stream().map(ConceptSuggestion::conceptId).distinct().toList();
    Set<UUID> selectable =
        eligibleIds.isEmpty() ? Set.of() : catalog.selectable(tenant, eligibleIds);
    Map<Integer, List<ConceptSuggestion>> approved = new LinkedHashMap<>();
    for (ConceptSuggestion row : eligible) {
      if (selectable.contains(row.conceptId())) {
        outcomes.put(row.id(), ConfirmationResult.CONFIRMED);
        approved.computeIfAbsent(row.candidateIndex(), ignored -> new ArrayList<>()).add(row);
      } else {
        outcomes.put(row.id(), ConfirmationResult.SKIPPED_UNAVAILABLE);
      }
    }
    if (!approved.isEmpty()) {
      batch = applyBulk(tenant, batch, active, approved);
    }
    List<Confirmation> results =
        suggestionIds.stream()
            .map(
                id ->
                    new Confirmation(
                        id,
                        requested.containsKey(id) ? requested.get(id).candidateIndex() : null,
                        outcomes.get(id)))
            .toList();
    return new ConfirmConceptSuggestionsResult(results, view(tenant, batch));
  }

  private QuestionImport applyBulk(
      TenantContext tenant,
      QuestionImport batch,
      Map<Integer, List<ConceptSuggestion>> active,
      Map<Integer, List<ConceptSuggestion>> approved) {
    List<ExtractedQuestion> candidates = new ArrayList<>(batch.candidates());
    List<ConceptSuggestion> decisions = new ArrayList<>();
    Instant now = Instant.now();
    for (Map.Entry<Integer, List<ConceptSuggestion>> entry : approved.entrySet()) {
      int index = entry.getKey();
      List<UUID> ids =
          entry.getValue().stream()
              .sorted(BY_CONFIDENCE)
              .map(ConceptSuggestion::conceptId)
              .toList();
      if (ids.size() > Question.MAX_CONCEPT_MAPPINGS) {
        throw new InvalidQuestionConceptSelectionException(List.of("/suggestionIds"));
      }
      UUID primary = ids.getFirst();
      Set<UUID> approvedIds =
          entry.getValue().stream().map(ConceptSuggestion::id).collect(Collectors.toSet());
      for (ConceptSuggestion row : active.getOrDefault(index, List.of())) {
        decisions.add(
            approvedIds.contains(row.id())
                ? row.confirmed(
                    tenant.accountId(), now, ReviewMode.BULK, primary.equals(row.conceptId()))
                : row.superseded());
      }
      candidates.set(index, candidates.get(index).conceptMapping(ids, primary));
    }
    suggestions.saveAll(decisions);
    return imports.save(batch.candidates(candidates));
  }

  @Override
  @Transactional
  public ConceptSuggestionQueueView reviewCandidate(
      TenantContext tenant, UUID importId, int index, List<UUID> conceptIds, UUID primary) {
    QuestionImport batch = load(tenant, importId, true);
    if (index < 0 || index >= batch.candidates().size()) throw new QuestionNotFoundException();
    if (!pending(batch, index)) throw new QuestionImportConflictException();
    Set<UUID> selected = validateSelection(tenant, conceptIds, primary);

    List<ConceptSuggestion> rows = activeByCandidate(batch).getOrDefault(index, List.of());
    List<ConceptSuggestion> decisions = new ArrayList<>();
    Instant now = Instant.now();
    for (ConceptSuggestion row : rows) {
      if (selected.remove(row.conceptId())) {
        boolean isPrimary = row.conceptId().equals(primary);
        decisions.add(
            row.status() == SuggestionStatus.CONFIRMED
                ? row.withPrimary(isPrimary)
                : row.confirmed(tenant.accountId(), now, ReviewMode.SINGLE, isPrimary));
      } else {
        decisions.add(
            row.status() == SuggestionStatus.CONFIRMED
                ? row.superseded()
                : row.rejected(tenant.accountId(), now));
      }
    }
    for (UUID id : conceptIds) {
      if (!selected.contains(id)) continue;
      decisions.add(
          new ConceptSuggestion(
              UUID.randomUUID(),
              tenant.tenantId(),
              importId,
              index,
              id,
              null,
              SuggestionOrigin.TEACHER,
              null,
              null,
              SuggestionStatus.CONFIRMED,
              id.equals(primary),
              tenant.accountId(),
              now,
              ReviewMode.SINGLE,
              now));
    }
    suggestions.saveAll(decisions);
    List<ExtractedQuestion> candidates = new ArrayList<>(batch.candidates());
    candidates.set(index, candidates.get(index).conceptMapping(conceptIds, primary));
    return view(tenant, imports.save(batch.candidates(candidates)));
  }

  private Set<UUID> validateSelection(TenantContext tenant, List<UUID> ids, UUID primary) {
    if (ids == null || ids.isEmpty() || ids.size() > Question.MAX_CONCEPT_MAPPINGS) {
      throw new InvalidQuestionConceptSelectionException(List.of("/conceptIds"));
    }
    List<UUID> distinct = ids.stream().filter(Objects::nonNull).distinct().toList();
    Set<UUID> selectable = distinct.isEmpty() ? Set.of() : catalog.selectable(tenant, distinct);
    List<String> invalid = new ArrayList<>();
    Set<UUID> selected = new HashSet<>();
    for (int index = 0; index < ids.size(); index++) {
      UUID id = ids.get(index);
      if (id == null || !selectable.contains(id) || !selected.add(id))
        invalid.add("/conceptIds/" + index);
    }
    if (primary != null && !ids.contains(primary)) invalid.add("/primaryConceptId");
    if (!invalid.isEmpty()) throw new InvalidQuestionConceptSelectionException(invalid);
    return selected;
  }

  private QuestionImport load(TenantContext tenant, UUID importId, boolean write) {
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_AUTHOR"))
      throw new QuestionAccessDeniedException();
    QuestionImport batch =
        imports
            .find(tenant.tenantId(), tenant.accountId(), importId, write)
            .orElseThrow(QuestionNotFoundException::new);
    if (batch.status() != ImportStatus.REVIEW_REQUIRED && batch.status() != ImportStatus.COMPLETED)
      throw new QuestionImportConflictException();
    return batch;
  }

  private boolean pending(QuestionImport batch, int index) {
    return index < batch.candidates().size()
        && batch.candidates().get(index).status() == CandidateStatus.PENDING;
  }

  private Map<Integer, List<ConceptSuggestion>> activeByCandidate(QuestionImport batch) {
    return suggestions.forImport(batch.workspaceId(), batch.id()).stream()
        .collect(Collectors.groupingBy(ConceptSuggestion::candidateIndex));
  }

  private ConceptSuggestionQueueView view(TenantContext tenant, QuestionImport batch) {
    Map<Integer, List<ConceptSuggestion>> grouped = activeByCandidate(batch);
    List<UUID> ids =
        grouped.values().stream()
            .flatMap(List::stream)
            .map(ConceptSuggestion::conceptId)
            .distinct()
            .toList();
    Map<UUID, QuestionConceptLabel> labels = ids.isEmpty() ? Map.of() : catalog.labels(tenant, ids);
    List<CandidateItem> items = new ArrayList<>();
    for (int index = 0; index < batch.candidates().size(); index++) {
      List<ConceptSuggestion> active = grouped.getOrDefault(index, List.of());
      List<Mapping> confirmed =
          active.stream()
              .filter(row -> row.status() == SuggestionStatus.CONFIRMED)
              .sorted(
                  Comparator.comparing(ConceptSuggestion::primary)
                      .reversed()
                      .thenComparing(BY_CONFIDENCE))
              .map(row -> mapping(row, labels))
              .toList();
      List<Mapping> open =
          active.stream()
              .filter(row -> row.status() == SuggestionStatus.SUGGESTED)
              .sorted(BY_CONFIDENCE)
              .map(row -> mapping(row, labels))
              .toList();
      items.add(
          new CandidateItem(
              index,
              batch.candidates().get(index).status(),
              !confirmed.isEmpty(),
              confirmed,
              open));
    }
    return new ConceptSuggestionQueueView(suggester.modelVersion(), threshold, List.copyOf(items));
  }

  private Mapping mapping(ConceptSuggestion row, Map<UUID, QuestionConceptLabel> labels) {
    return new Mapping(
        row.id(),
        row.conceptId(),
        labels.get(row.conceptId()),
        row.confidence(),
        ConceptSuggestionPolicy.isHighConfidence(row, threshold),
        row.origin(),
        row.modelVersion(),
        row.status(),
        row.primary(),
        row.reviewedBy(),
        row.reviewedAt(),
        row.reviewMode());
  }
}
