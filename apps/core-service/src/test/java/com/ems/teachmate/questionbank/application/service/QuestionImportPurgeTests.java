package com.ems.teachmate.questionbank.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.media.application.port.out.ObjectStorage;
import com.ems.teachmate.media.domain.exception.MediaStorageException;
import com.ems.teachmate.questionbank.application.port.out.QuestionImportStore;
import com.ems.teachmate.questionbank.domain.model.*;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.transaction.*;

class QuestionImportPurgeTests {
  final QuestionImportStore imports = mock(QuestionImportStore.class);
  final ObjectStorage storage = mock(ObjectStorage.class);
  final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
  final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
  final QuestionImportPurge job =
      new QuestionImportPurge(
          imports,
          storage,
          transactions,
          metrics,
          Duration.ofDays(30),
          Duration.ofDays(7),
          Duration.ofDays(30));
  final Instant now = Instant.parse("2026-11-26T03:00:00Z");

  @BeforeEach
  void setup() {
    when(transactions.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
    when(imports.tryPurgeLock()).thenReturn(true);
  }

  QuestionImport batch(ImportStatus status, Instant updated) {
    UUID id = UUID.randomUUID();
    UUID workspace = UUID.randomUUID();
    return new QuestionImport(
        id,
        workspace,
        UUID.randomUUID(),
        "test.docx",
        "docx",
        "question-imports/" + workspace + "/" + id + "/source.docx",
        UUID.randomUUID(),
        "hash",
        "parser",
        List.of(),
        now.minus(Duration.ofDays(90)),
        status,
        1,
        0,
        "{\"stage\":\"PARSED\"}",
        null,
        null,
        1,
        "math",
        updated);
  }

  @Test
  void exactBoundariesAndActiveStatuses() {
    for (ImportStatus status :
        List.of(ImportStatus.COMPLETED, ImportStatus.REVIEW_REQUIRED, ImportStatus.FAILED)) {
      Duration retention = Duration.ofDays(status == ImportStatus.FAILED ? 7 : 30);
      assertThat(job.due(batch(status, now.minus(retention)), now)).isTrue();
      assertThat(job.due(batch(status, now.minus(retention).plusNanos(1)), now)).isFalse();
      assertThat(job.due(batch(status, now.minus(retention)).purged(now), now)).isFalse();
    }
    for (ImportStatus status :
        List.of(ImportStatus.QUEUED, ImportStatus.PROCESSING, ImportStatus.EXPIRED))
      assertThat(job.due(batch(status, now.minus(Duration.ofDays(60))), now)).isFalse();
  }

  @Test
  void completionClockDoesNotResetWithLaterUpdates() {
    QuestionImport original = batch(ImportStatus.COMPLETED, now.minus(Duration.ofDays(31)));
    QuestionImport updated =
        original.state(
            ImportStatus.COMPLETED,
            1,
            0,
            null,
            null,
            original.candidates(),
            1,
            "math",
            original.checkpoint());
    assertThat(updated.completedAt()).isEqualTo(original.completedAt());
    assertThat(job.due(updated, now)).isTrue();
  }

  @Test
  void lockLoserDoesNoWork() {
    when(imports.tryPurgeLock()).thenReturn(false);
    job.run();
    verify(imports, never()).purgeCandidates(any(), any(), any());
    verifyNoInteractions(storage);
  }

  @Test
  void deletesWholePrivatePrefixAndPreservesEvidence() {
    QuestionImport batch = batch(ImportStatus.REVIEW_REQUIRED, now.minus(Duration.ofDays(40)));
    String prefix = prefix(batch);
    when(imports.purgeCandidates(any(), any(), any())).thenReturn(List.of(batch.id()));
    when(imports.lockInternal(batch.id())).thenReturn(Optional.of(batch));
    when(storage.list(prefix)).thenReturn(List.of(batch.objectKey(), prefix + "media/orphan.png"));
    job.run();
    verify(storage).delete(batch.objectKey());
    verify(storage).delete(prefix + "media/orphan.png");
    org.mockito.ArgumentCaptor<QuestionImport> saved =
        org.mockito.ArgumentCaptor.forClass(QuestionImport.class);
    verify(imports).save(saved.capture());
    assertThat(saved.getValue().sourcePurgedAt()).isNotNull();
    assertThat(saved.getValue().status()).isEqualTo(ImportStatus.EXPIRED);
    assertThat(saved.getValue().candidates()).isEqualTo(batch.candidates());
    assertThat(saved.getValue().checkpoint()).isEqualTo(batch.checkpoint());
    assertThat(saved.getValue().updatedAt()).isEqualTo(batch.updatedAt());
    assertThat(metrics.counter("question.import.purge.objects.deleted").count()).isEqualTo(2);
    verify(storage, never()).delete(startsWith("question-image/"));
  }

  @Test
  void partialFailureRetriesRemainingObjectsAndContinuesOtherImports() {
    QuestionImport failed = batch(ImportStatus.FAILED, now.minus(Duration.ofDays(40)));
    QuestionImport other = batch(ImportStatus.COMPLETED, now.minus(Duration.ofDays(40)));
    String image = prefix(failed) + "media/orphan.jpg";
    when(imports.purgeCandidates(any(), any(), any())).thenReturn(List.of(failed.id(), other.id()));
    when(imports.lockInternal(failed.id())).thenReturn(Optional.of(failed));
    when(imports.lockInternal(other.id())).thenReturn(Optional.of(other));
    when(storage.list(prefix(failed)))
        .thenReturn(List.of(failed.objectKey(), image), List.of(image));
    doThrow(new MediaStorageException("test", new java.io.IOException()))
        .doNothing()
        .when(storage)
        .delete(image);
    job.run();
    verify(imports, never()).save(argThat(b -> b.id().equals(failed.id())));
    verify(imports).save(argThat(b -> b.id().equals(other.id())));
    job.run();
    verify(imports).save(argThat(b -> b.id().equals(failed.id()) && b.sourcePurgedAt() != null));
    assertThat(metrics.counter("question.import.purge.errors").count()).isEqualTo(1);
    assertThat(metrics.counter("question.import.purge.objects.deleted").count()).isEqualTo(2);
  }

  @Test
  void rechecksRowAfterConcurrentTeacherActivity() {
    QuestionImport recent = batch(ImportStatus.REVIEW_REQUIRED, Instant.now());
    when(imports.purgeCandidates(any(), any(), any())).thenReturn(List.of(recent.id()));
    when(imports.lockInternal(recent.id())).thenReturn(Optional.of(recent));
    job.run();
    verifyNoInteractions(storage);
    verify(imports, never()).save(any());
  }

  String prefix(QuestionImport batch) {
    return "question-imports/" + batch.workspaceId() + "/" + batch.id() + "/";
  }
}
