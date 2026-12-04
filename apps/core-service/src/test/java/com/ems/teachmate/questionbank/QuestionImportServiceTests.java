package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.media.application.port.out.*;
import com.ems.teachmate.questionbank.application.command.SaveQuestionCommand;
import com.ems.teachmate.questionbank.application.port.in.*;
import com.ems.teachmate.questionbank.application.port.in.QuestionImportUseCase.BulkResult;
import com.ems.teachmate.questionbank.application.port.out.*;
import com.ems.teachmate.questionbank.application.query.QuestionImportView;
import com.ems.teachmate.questionbank.application.query.QuestionView;
import com.ems.teachmate.questionbank.application.service.*;
import com.ems.teachmate.questionbank.domain.exception.*;
import com.ems.teachmate.questionbank.domain.model.*;
import com.ems.teachmate.questionbank.infrastructure.extraction.DocxQuestionExtractor;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.*;
import tools.jackson.databind.ObjectMapper;

class QuestionImportServiceTests {
  final RbacStore rbac = mock(RbacStore.class);
  final QuestionImportStore imports = mock(QuestionImportStore.class);
  final QuestionStore questions = mock(QuestionStore.class);
  final QuestionMetadataUseCase metadata = mock(QuestionMetadataUseCase.class);
  final ObjectStorage storage = mock(ObjectStorage.class);
  final MediaStore media = mock(MediaStore.class);
  final QuestionImportEvents events = mock(QuestionImportEvents.class);
  final PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
  final TenantContext tenant = new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test");
  final UUID id = UUID.randomUUID();
  final PlanFeatures planFeatures = mock(PlanFeatures.class);
  final QuestionImportService service =
      new QuestionImportService(
          rbac,
          planFeatures,
          imports,
          questions,
          metadata,
          storage,
          media,
          events,
          new ObjectMapper(),
          tx);

  @Test
  void purgedSourceAndMediaReturnGoneAfterOwnershipChecks() {
    QuestionImport batch =
        new QuestionImport(
                id,
                tenant.tenantId(),
                tenant.accountId(),
                "test.docx",
                "docx",
                "key",
                UUID.randomUUID(),
                "hash",
                "parser",
                List.of(),
                Instant.now())
            .purged(Instant.now());
    when(imports.find(tenant.tenantId(), tenant.accountId(), id, false))
        .thenReturn(Optional.of(batch));
    assertThatThrownBy(() -> service.source(tenant, id))
        .isInstanceOf(QuestionImportSourceGoneException.class);
    assertThatThrownBy(() -> service.media(tenant, id, "a".repeat(64)))
        .isInstanceOf(QuestionImportSourceGoneException.class);
    assertThat(service.get(tenant, id).sourcePurgedAt()).isEqualTo(batch.sourcePurgedAt());
    when(imports.find(tenant.tenantId(), tenant.accountId(), id, false))
        .thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.source(tenant, id))
        .isInstanceOf(QuestionNotFoundException.class);
    when(rbac.hasEffectivePermission(any(), any(), any())).thenReturn(false);
    assertThatThrownBy(() -> service.media(tenant, id, "a".repeat(64)))
        .isInstanceOf(QuestionAccessDeniedException.class);
    verifyNoInteractions(storage);
  }

  @Test
  void missingPlanFeatureStopsBeforeStorageAndDatabase() throws Exception {
    denyImportFeature();
    assertThatThrownBy(
            () ->
                service.extract(
                    tenant,
                    DocxQuestionExtractorTests.docx("Câu 1. Test"),
                    "test.docx",
                    DocxQuestionExtractor.DOCX,
                    UUID.randomUUID()))
        .isInstanceOf(
            com.ems.teachmate.subscription.domain.exception.PlanFeatureNotIncludedException.class);
    verify(imports, never()).save(any());
    verifyNoInteractions(storage, events);
  }

  @Test
  void acceptedUploadReplayStillReturnsStoredImportAfterDowngrade() throws Exception {
    UUID key = UUID.randomUUID();
    byte[] bytes = DocxQuestionExtractorTests.docx("Câu 1. Test");
    service.extract(tenant, bytes, "a.docx", DocxQuestionExtractor.DOCX, key);
    ArgumentCaptor<QuestionImport> capture = ArgumentCaptor.forClass(QuestionImport.class);
    verify(imports).save(capture.capture());
    when(imports.findByRequestKey(tenant.tenantId(), tenant.accountId(), key))
        .thenReturn(Optional.of(capture.getValue()));
    denyImportFeature();
    assertThat(service.extract(tenant, bytes, "a.docx", DocxQuestionExtractor.DOCX, key).id())
        .isEqualTo(capture.getValue().id());
    verify(imports, times(1)).save(any());
    verify(storage, times(1)).put(anyString(), any(), anyLong(), anyString());
  }

  private void denyImportFeature() {
    doThrow(
            new com.ems.teachmate.subscription.domain.exception.PlanFeatureNotIncludedException(
                "Gói thử", com.ems.teachmate.subscription.domain.model.FeatureCode.QUESTION_IMPORT))
        .when(planFeatures)
        .requireIncluded(tenant.tenantId());
  }

  @BeforeEach
  void setup() {
    when(rbac.hasEffectivePermission(any(), any(), any())).thenReturn(true);
    when(imports.save(any())).thenAnswer(a -> a.getArgument(0));
    when(tx.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
  }

  @Test
  void uploadQueuesWithoutParsingAndOutboxInSameTransaction() throws Exception {
    QuestionImportView view =
        service.extract(
            tenant,
            DocxQuestionExtractorTests.docx("Câu 1. Test"),
            "a.docx",
            DocxQuestionExtractor.DOCX,
            UUID.randomUUID());
    assertThat(view.status()).isEqualTo(ImportStatus.QUEUED);
    assertThat(view.candidates()).isEmpty();
    verify(events).requested(any());
    verifyNoInteractions(metadata);
    verify(storage).put(anyString(), any(), anyLong(), eq(DocxQuestionExtractor.DOCX));
  }

  @Test
  void quotaAndReplayAreSerializedPerOwner() throws Exception {
    when(imports.activeCount(any(), any())).thenReturn(5L);
    assertThatThrownBy(
            () ->
                service.extract(
                    tenant,
                    DocxQuestionExtractorTests.docx("Câu 1. Test"),
                    "a.docx",
                    DocxQuestionExtractor.DOCX,
                    UUID.randomUUID()))
        .isInstanceOfSatisfying(
            QuestionImportException.class,
            e -> assertThat(e.code()).isEqualTo("IMPORT_QUOTA_EXCEEDED"));
    verify(imports).lockOwner(tenant.accountId());
    verifyNoInteractions(storage);
  }

  @Test
  void replayReturnsSameImportAndChangedSourceConflicts() throws Exception {
    UUID key = UUID.randomUUID();
    byte[] bytes = DocxQuestionExtractorTests.docx("Câu 1. Test");
    service.extract(tenant, bytes, "a.docx", DocxQuestionExtractor.DOCX, key);
    ArgumentCaptor<QuestionImport> capture = ArgumentCaptor.forClass(QuestionImport.class);
    verify(imports).save(capture.capture());
    when(imports.findByRequestKey(tenant.tenantId(), tenant.accountId(), key))
        .thenReturn(Optional.of(capture.getValue()));
    assertThat(service.extract(tenant, bytes, "a.docx", DocxQuestionExtractor.DOCX, key).id())
        .isEqualTo(capture.getValue().id());
    assertThatThrownBy(
            () ->
                service.extract(
                    tenant,
                    DocxQuestionExtractorTests.docx("Câu 1. Changed"),
                    "a.docx",
                    DocxQuestionExtractor.DOCX,
                    key))
        .isInstanceOf(QuestionImportConflictException.class);
  }

  @Test
  void pdfIsRejectedBeforeStorage() {
    assertThatThrownBy(
            () ->
                service.extract(
                    tenant, "%PDF-".getBytes(), "x.pdf", "application/pdf", UUID.randomUUID()))
        .isInstanceOfSatisfying(
            QuestionImportException.class,
            e -> assertThat(e.code()).isEqualTo("UNSUPPORTED_FORMAT"));
    verifyNoInteractions(storage);
  }

  @Test
  void authorizationAndOwnerIsolationApplyToEveryLookup() {
    when(rbac.hasEffectivePermission(any(), any(), any())).thenReturn(false);
    assertThatThrownBy(() -> service.get(tenant, id))
        .isInstanceOf(QuestionAccessDeniedException.class);
    assertThatThrownBy(() -> service.source(tenant, id))
        .isInstanceOf(QuestionAccessDeniedException.class);
    assertThatThrownBy(() -> service.media(tenant, id, "a".repeat(64)))
        .isInstanceOf(QuestionAccessDeniedException.class);
    verifyNoInteractions(imports, storage);
  }

  @Test
  void taxonomyResolvesOnlyPendingCandidates() {
    QuestionImport b = batch(List.of(candidate("a"), candidate("b").discarded()));
    existing(b);
    QuestionImportView result =
        service.taxonomy(
            tenant, id, List.of(0, 1), "toan-12", CognitiveLevel.NHAN_BIET, List.of("concept"));
    assertThat(result.candidates().getFirst().unresolved()).doesNotContain("taxonomy");
    assertThat(result.candidates().get(1).status()).isEqualTo(CandidateStatus.DISCARDED);
  }

  @Test
  void discardingLastPendingCandidateCompletesTheImport() {
    existing(batch(List.of(candidate("a"))));
    assertThat(service.discard(tenant, id, 0).status()).isEqualTo(ImportStatus.COMPLETED);
    verifyNoInteractions(metadata);
  }

  @Test
  void bulkReturnsIndependentOutcomes() {
    ExtractedQuestion verified = candidate("v").reviewed(UUID.randomUUID());
    ExtractedQuestion unresolved = candidate("u");
    ExtractedQuestion duplicate = ready("d").duplicate("candidate:0");
    existing(batch(List.of(verified, unresolved, duplicate)));
    List<BulkResult> result = service.verifyMany(tenant, id, List.of(0, 1, 2));
    assertThat(result)
        .extracting(BulkResult::result)
        .containsExactly("ALREADY_VERIFIED", "SKIPPED_UNRESOLVED", "SKIPPED_DUPLICATE");
    verifyNoInteractions(metadata);
  }

  @Test
  void originalCanBeVerifiedBeforeItsMarkedCopyAndDiscardedCopiesAreIgnored() {
    for (boolean discarded : List.of(false, true)) {
      ExtractedQuestion copy = ready("Original").duplicate("candidate:0");
      existing(batch(List.of(ready("Original"), discarded ? copy.discarded() : copy)));
      QuestionView saved = mock(QuestionView.class);
      when(saved.id()).thenReturn(UUID.randomUUID());
      when(metadata.create(any())).thenReturn(saved);
      assertThat(service.verifyMany(tenant, id, List.of(0)).getFirst().result())
          .isEqualTo("VERIFIED");
    }
  }

  @Test
  void discardedUnmarkedDuplicateDoesNotBlockIndividualVerification() {
    ExtractedQuestion original = ready("Original");
    existing(batch(List.of(original, ready("Original").discarded())));
    QuestionView saved = mock(QuestionView.class);
    when(saved.id()).thenReturn(UUID.randomUUID());
    when(metadata.create(any())).thenReturn(saved);
    SaveQuestionCommand command =
        new SaveQuestionCommand(
            tenant,
            null,
            original.content(),
            original.type(),
            original.answerItems(),
            original.shortAnswer(),
            original.shortAnswerMaxLength(),
            null,
            original.subject(),
            60,
            original.cognitiveLevel(),
            QuestionVisibility.PRIVATE,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            original.concepts(),
            null,
            null);
    assertThat(service.verify(id, 0, command, ExtractedQuestion.FIELDS, false)).isSameAs(saved);
    ArgumentCaptor<SaveQuestionCommand> capture =
        ArgumentCaptor.forClass(SaveQuestionCommand.class);
    verify(metadata).create(capture.capture());
    assertThat(capture.getValue().concepts()).containsExactly("concept");
    assertThat(capture.getValue().conceptIds()).isNull();
    assertThat(capture.getValue().primaryConceptId()).isNull();
  }

  @Test
  void individualAndBulkVerificationUseConfirmedConceptIdsInsteadOfTags() {
    UUID primary = UUID.randomUUID();
    ExtractedQuestion candidate = ready("Original").conceptMapping(List.of(primary), primary);
    existing(batch(List.of(candidate)));
    QuestionView saved = mock(QuestionView.class);
    when(saved.id()).thenReturn(UUID.randomUUID());
    when(metadata.create(any())).thenReturn(saved);
    SaveQuestionCommand corrected =
        new SaveQuestionCommand(
            tenant,
            null,
            candidate.content(),
            candidate.type(),
            candidate.answerItems(),
            candidate.shortAnswer(),
            candidate.shortAnswerMaxLength(),
            null,
            candidate.subject(),
            60,
            candidate.cognitiveLevel(),
            QuestionVisibility.PRIVATE,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            List.of(),
            List.of(UUID.randomUUID()),
            null);

    assertThat(service.verify(id, 0, corrected, ExtractedQuestion.FIELDS, false)).isSameAs(saved);
    assertThat(service.verifyMany(tenant, id, List.of(0)).getFirst().result())
        .isEqualTo("VERIFIED");

    ArgumentCaptor<SaveQuestionCommand> capture =
        ArgumentCaptor.forClass(SaveQuestionCommand.class);
    verify(metadata, times(2)).create(capture.capture());
    assertThat(capture.getAllValues())
        .allSatisfy(
            command -> {
              assertThat(command.concepts()).isEmpty();
              assertThat(command.conceptIds()).containsExactly(primary);
              assertThat(command.primaryConceptId()).isEqualTo(primary);
            });
  }

  @Test
  void existingCandidateJsonWithoutNewFieldsStillDeserializes() {
    ExtractedQuestion legacy =
        new ObjectMapper()
            .readValue(
                """
        {"content":"Câu cũ","concepts":["Nhãn cũ"],"unresolved":["taxonomy"],"pageEstimated":true}
        """,
                ExtractedQuestion.class);
    assertThat(legacy.concepts()).containsExactly("Nhãn cũ");
    assertThat(legacy.conceptIds()).isEmpty();
    assertThat(legacy.primaryConceptId()).isNull();
  }

  @Test
  void realtimeDuplicatesReturnSkippedDuplicateInBulk() {
    existing(batch(List.of(ready("Original"))));
    when(questions.findDuplicate(tenant.tenantId(), "original"))
        .thenReturn(Optional.of(UUID.randomUUID()));
    assertThat(service.verifyMany(tenant, id, List.of(0)).getFirst().result())
        .isEqualTo("SKIPPED_DUPLICATE");
    verifyNoInteractions(metadata);
  }

  @Test
  void retryIsOnlyForFailedAndCapsManualAttempts() {
    QuestionImport b =
        batch(List.of())
            .state(ImportStatus.FAILED, 3, 2, "TIMEOUT", null, List.of(), null, null, "{}");
    existing(b);
    assertThat(service.retry(tenant, id).status()).isEqualTo(ImportStatus.QUEUED);
    verify(events).requested(any());
    existing(b.state(ImportStatus.FAILED, 3, 3, "TIMEOUT", null, List.of(), null, null, "{}"));
    assertThatThrownBy(() -> service.retry(tenant, id))
        .isInstanceOf(QuestionImportConflictException.class);
  }

  void existing(QuestionImport b) {
    when(imports.find(tenant.tenantId(), tenant.accountId(), id, true)).thenReturn(Optional.of(b));
  }

  QuestionImport batch(List<ExtractedQuestion> candidates) {
    return new QuestionImport(
        id,
        tenant.tenantId(),
        tenant.accountId(),
        "a.docx",
        DocxQuestionExtractor.DOCX,
        "source",
        UUID.randomUUID(),
        "hash",
        "docx-parser-v1",
        candidates,
        Instant.now());
  }

  static ExtractedQuestion candidate(String content) {
    return new ExtractedQuestion(
        content,
        QuestionType.SHORT_ANSWER,
        List.of(),
        "4",
        4,
        null,
        null,
        60,
        null,
        List.of(),
        Map.of(),
        List.of("taxonomy"),
        null,
        null);
  }

  static ExtractedQuestion ready(String content) {
    return candidate(content).taxonomy("toan-12", CognitiveLevel.NHAN_BIET, List.of("concept"));
  }
}
