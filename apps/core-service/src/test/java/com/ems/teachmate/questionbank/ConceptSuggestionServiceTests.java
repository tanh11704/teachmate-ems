package com.ems.teachmate.questionbank;

import static com.ems.teachmate.questionbank.application.port.in.ConceptSuggestionUseCase.ConfirmationResult.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.questionbank.application.port.in.ConceptSuggestionUseCase.ConfirmConceptSuggestionsResult;
import com.ems.teachmate.questionbank.application.port.in.ConceptSuggestionUseCase.Confirmation;
import com.ems.teachmate.questionbank.application.port.out.*;
import com.ems.teachmate.questionbank.application.port.out.ConceptSuggester.ConceptOption;
import com.ems.teachmate.questionbank.application.port.out.ConceptSuggester.ScoredConcept;
import com.ems.teachmate.questionbank.application.query.ConceptSuggestionQueueView;
import com.ems.teachmate.questionbank.application.service.ConceptSuggestionService;
import com.ems.teachmate.questionbank.domain.exception.*;
import com.ems.teachmate.questionbank.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ConceptSuggestionServiceTests {
  private final RbacStore rbac = mock(RbacStore.class);
  private final QuestionImportStore imports = mock(QuestionImportStore.class);
  private final ConceptSuggestionStore store = mock(ConceptSuggestionStore.class);
  private final ConceptCatalog catalog = mock(ConceptCatalog.class);
  private final ConceptSuggester suggester = mock(ConceptSuggester.class);
  private final ConceptSuggestionService service =
      new ConceptSuggestionService(rbac, imports, store, catalog, suggester, 0.9, 3);
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test");
  private final UUID importId = UUID.randomUUID();
  private final UUID subjectId = UUID.randomUUID();
  private final Map<UUID, ConceptSuggestion> rows = new LinkedHashMap<>();
  private QuestionImport batch;

  @BeforeEach
  void setup() {
    batch =
        new QuestionImport(
            importId,
            tenant.tenantId(),
            tenant.accountId(),
            "test.docx",
            "test/docx",
            "fixture",
            UUID.randomUUID(),
            "hash",
            "parser",
            List.of(
                QuestionImportServiceTests.ready("First"),
                QuestionImportServiceTests.ready("Second"),
                QuestionImportServiceTests.ready("Discarded").discarded()),
            Instant.now());
    when(rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_AUTHOR"))
        .thenReturn(true);
    when(imports.find(eq(tenant.tenantId()), eq(tenant.accountId()), eq(importId), anyBoolean()))
        .thenAnswer(call -> Optional.of(batch));
    when(imports.save(any()))
        .thenAnswer(
            call -> {
              batch = call.getArgument(0);
              return batch;
            });
    when(store.forImport(tenant.tenantId(), importId))
        .thenAnswer(
            call ->
                rows.values().stream()
                    .filter(
                        row ->
                            row.status() == SuggestionStatus.CONFIRMED
                                || row.status() == SuggestionStatus.SUGGESTED)
                    .toList());
    when(store.findByIds(eq(tenant.tenantId()), eq(importId), any()))
        .thenAnswer(
            call -> {
              Collection<UUID> ids = call.getArgument(2);
              return rows.values().stream().filter(row -> ids.contains(row.id())).toList();
            });
    doAnswer(
            call -> {
              List<ConceptSuggestion> decisions = call.getArgument(0);
              decisions.forEach(row -> rows.put(row.id(), row));
              return null;
            })
        .when(store)
        .saveAll(anyList());
    when(suggester.modelVersion()).thenReturn("test-v1");
  }

  @Test
  void regenerationSupersedesOpenRowsAndNeverChangesLockedOrDiscardedCandidates() {
    ConceptSuggestion old = addSuggestion(0, 0.96);
    ConceptSuggestion locked = lock(1);
    ConceptSuggestion discarded = addSuggestion(2, 0.99);
    ConceptOption option = new ConceptOption(old.conceptId(), "Một", "Chương", "Bài", true);
    when(catalog.subjectConcepts(tenant, subjectId, true)).thenReturn(List.of(option));
    when(suggester.suggest("First", List.of(option)))
        .thenReturn(List.of(new ScoredConcept(old.conceptId(), 0.92)));

    ConceptSuggestionQueueView queue = service.generate(tenant, importId, subjectId, true);

    assertThat(rows.get(old.id()).status()).isEqualTo(SuggestionStatus.SUPERSEDED);
    assertThat(rows.get(locked.id())).isEqualTo(locked);
    assertThat(rows.get(discarded.id())).isEqualTo(discarded);
    assertThat(queue.items().getFirst().open())
        .singleElement()
        .satisfies(
            row -> {
              assertThat(row.suggestionId()).isNotEqualTo(old.id());
              assertThat(row.origin()).isEqualTo(SuggestionOrigin.AI);
              assertThat(row.status()).isEqualTo(SuggestionStatus.SUGGESTED);
              assertThat(row.reviewedBy()).isNull();
              assertThat(row.highConfidence()).isTrue();
              assertThat(row.label()).isNull();
            });
    assertThat(queue.items().getFirst().locked()).isFalse();
    verify(suggester).suggest(any(), any());
    verify(imports, never()).save(any());
    verify(imports).find(tenant.tenantId(), tenant.accountId(), importId, true);
  }

  @Test
  void bulkConfirmationUsesTheThresholdPrimaryAndSingleCatalogLookup() {
    ConceptSuggestion best = addSuggestion(0, 0.97);
    ConceptSuggestion cutoff = addSuggestion(0, 0.90);
    ConceptSuggestion low = addSuggestion(0, 0.899);
    ConceptSuggestion unavailable = addSuggestion(1, 0.99);
    ConceptSuggestion discarded = addSuggestion(2, 0.99);
    UUID missing = UUID.randomUUID();
    when(catalog.selectable(eq(tenant), any()))
        .thenReturn(Set.of(best.conceptId(), cutoff.conceptId()));

    List<UUID> request =
        List.of(low.id(), cutoff.id(), best.id(), unavailable.id(), discarded.id(), missing);
    ConfirmConceptSuggestionsResult result = service.confirm(tenant, importId, request);

    assertThat(result.results())
        .extracting(Confirmation::suggestionId)
        .containsExactlyElementsOf(request);
    assertThat(result.results())
        .extracting(Confirmation::result)
        .containsExactly(
            SKIPPED_LOW_CONFIDENCE,
            CONFIRMED,
            CONFIRMED,
            SKIPPED_UNAVAILABLE,
            SKIPPED_NOT_PENDING,
            NOT_FOUND);
    assertThat(result.results().getLast().candidateIndex()).isNull();
    assertThat(rows.get(best.id()))
        .satisfies(
            row -> {
              assertThat(row.reviewedBy()).isEqualTo(tenant.accountId());
              assertThat(row.reviewedAt()).isNotNull();
              assertThat(row.reviewMode()).isEqualTo(ReviewMode.BULK);
              assertThat(row.confidence()).isEqualTo(0.97);
              assertThat(row.modelVersion()).isEqualTo("test-v1");
              assertThat(row.primary()).isTrue();
            });
    assertThat(batch.candidates().getFirst().conceptIds())
        .containsExactly(best.conceptId(), cutoff.conceptId());
    assertThat(batch.candidates().getFirst().primaryConceptId()).isEqualTo(best.conceptId());
    assertThat(rows.get(low.id()).status()).isEqualTo(SuggestionStatus.SUPERSEDED);
    assertThat(rows.get(unavailable.id()).status()).isEqualTo(SuggestionStatus.SUGGESTED);
    verify(catalog)
        .selectable(tenant, List.of(cutoff.conceptId(), best.conceptId(), unavailable.conceptId()));
  }

  @Test
  void retryAgainstLockedCandidateCannotReplaceTheMapping() {
    ConceptSuggestion locked = lock(0);
    ConceptSuggestion other = addSuggestion(0, 1.0);
    assertThat(service.confirm(tenant, importId, List.of(other.id(), locked.id())).results())
        .extracting(Confirmation::result)
        .containsExactly(SKIPPED_LOCKED, SKIPPED_LOCKED);
    assertThat(batch.candidates().getFirst().conceptIds()).containsExactly(locked.conceptId());
    verify(catalog, never()).selectable(any(), any());
    verify(imports, never()).save(any());
  }

  @Test
  void lowConfidenceCanOnlyBeConfirmedInSingleReviewAndTeacherChoiceHasSeparateProvenance() {
    ConceptSuggestion old = lock(0);
    ConceptSuggestion chosen = addSuggestion(0, 0.43);
    ConceptSuggestion rejected = addSuggestion(0, 0.51);
    UUID manual = UUID.randomUUID();
    List<UUID> ids = List.of(chosen.conceptId(), manual);
    when(catalog.selectable(tenant, ids)).thenReturn(Set.copyOf(ids));

    ConceptSuggestionQueueView result = service.reviewCandidate(tenant, importId, 0, ids, manual);

    assertThat(rows.get(old.id()).status()).isEqualTo(SuggestionStatus.SUPERSEDED);
    assertThat(rows.get(rejected.id()).status()).isEqualTo(SuggestionStatus.REJECTED);
    assertThat(rows.get(rejected.id()).reviewedBy()).isEqualTo(tenant.accountId());
    assertThat(rows.get(chosen.id()).reviewMode()).isEqualTo(ReviewMode.SINGLE);
    assertThat(rows.get(chosen.id()).origin()).isEqualTo(SuggestionOrigin.AI);
    assertThat(rows.get(chosen.id()).confidence()).isEqualTo(0.43);
    assertThat(rows.get(chosen.id()).modelVersion()).isEqualTo("test-v1");
    assertThat(result.items().getFirst().confirmed().getFirst())
        .satisfies(
            row -> {
              assertThat(row.conceptId()).isEqualTo(manual);
              assertThat(row.origin()).isEqualTo(SuggestionOrigin.TEACHER);
              assertThat(row.reviewMode()).isEqualTo(ReviewMode.SINGLE);
              assertThat(row.primary()).isTrue();
            });
    assertThat(batch.candidates().getFirst().conceptIds()).containsExactlyElementsOf(ids);
  }

  @Test
  void reportsInvalidSingleSelectionPointers() {
    UUID allowed = UUID.randomUUID();
    UUID unknown = UUID.randomUUID();
    when(catalog.selectable(tenant, List.of(allowed, unknown))).thenReturn(Set.of(allowed));

    assertThatThrownBy(
            () ->
                service.reviewCandidate(
                    tenant, importId, 0, List.of(allowed, allowed, unknown), UUID.randomUUID()))
        .isInstanceOfSatisfying(
            InvalidQuestionConceptSelectionException.class,
            error ->
                assertThat(error.fields())
                    .containsExactly("/conceptIds/1", "/conceptIds/2", "/primaryConceptId"));
    verify(imports, never()).save(any());
  }

  @Test
  void checksAuthorPermissionBeforeAccessingAnyResource() {
    when(rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_AUTHOR"))
        .thenReturn(false);
    assertThatThrownBy(() -> service.generate(tenant, importId, subjectId, false))
        .isInstanceOf(QuestionAccessDeniedException.class);
    verifyNoInteractions(imports, store, catalog, suggester);
  }

  @Test
  void hidesImportsOfForeignOwnersAndTenants() {
    for (TenantContext caller :
        List.of(
            new TenantContext(tenant.tenantId(), UUID.randomUUID(), "peer"),
            new TenantContext(UUID.randomUUID(), tenant.accountId(), "foreign"))) {
      when(rbac.hasEffectivePermission(caller.accountId(), caller.tenantId(), "CONTENT_AUTHOR"))
          .thenReturn(true);
      assertThatThrownBy(() -> service.queue(caller, importId))
          .isInstanceOf(QuestionNotFoundException.class);
    }
    verifyNoInteractions(store, catalog, suggester);
  }

  @Test
  void rejectsImportsOutsideReviewAndInvalidConfirmationBatches() {
    List<UUID> oversized = IntStream.range(0, 101).mapToObj(index -> UUID.randomUUID()).toList();
    UUID duplicate = UUID.randomUUID();
    for (List<UUID> ids : List.of(List.<UUID>of(), oversized, List.of(duplicate, duplicate))) {
      assertThatThrownBy(() -> service.confirm(tenant, importId, ids))
          .isInstanceOf(InvalidQuestionConceptSelectionException.class);
    }
    batch =
        batch.state(ImportStatus.PROCESSING, 1, 0, null, null, batch.candidates(), 1, null, "{}");
    assertThatThrownBy(() -> service.generate(tenant, importId, subjectId, true))
        .isInstanceOf(QuestionImportConflictException.class);
    verifyNoInteractions(store, catalog, suggester);
  }

  private ConceptSuggestion addSuggestion(int index, double confidence) {
    ConceptSuggestion row =
        new ConceptSuggestion(
            UUID.randomUUID(),
            tenant.tenantId(),
            importId,
            index,
            UUID.randomUUID(),
            subjectId,
            SuggestionOrigin.AI,
            confidence,
            "test-v1",
            SuggestionStatus.SUGGESTED,
            false,
            null,
            null,
            null,
            Instant.now());
    rows.put(row.id(), row);
    return row;
  }

  private ConceptSuggestion lock(int index) {
    ConceptSuggestion locked =
        addSuggestion(index, 0.95)
            .confirmed(tenant.accountId(), Instant.now(), ReviewMode.BULK, true);
    rows.put(locked.id(), locked);
    List<ExtractedQuestion> candidates = new ArrayList<>(batch.candidates());
    candidates.set(
        index,
        candidates.get(index).conceptMapping(List.of(locked.conceptId()), locked.conceptId()));
    batch = batch.candidates(candidates);
    return locked;
  }
}
