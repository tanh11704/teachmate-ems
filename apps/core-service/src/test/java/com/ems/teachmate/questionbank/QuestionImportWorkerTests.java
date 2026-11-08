package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.media.application.port.out.ObjectStorage;
import com.ems.teachmate.media.application.port.out.ObjectStorage.StoredObject;
import com.ems.teachmate.questionbank.application.port.out.*;
import com.ems.teachmate.questionbank.application.port.out.QuestionDocumentExtractor.Extraction;
import com.ems.teachmate.questionbank.application.service.*;
import com.ems.teachmate.questionbank.domain.exception.QuestionImportException;
import com.ems.teachmate.questionbank.domain.model.*;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.springframework.transaction.*;
import tools.jackson.databind.ObjectMapper;

class QuestionImportWorkerTests {
  final QuestionImportStore imports = mock(QuestionImportStore.class);
  final QuestionDocumentExtractor extractor = mock(QuestionDocumentExtractor.class);
  final ObjectStorage storage = mock(ObjectStorage.class);
  final QuestionStore questions = mock(QuestionStore.class);
  final QuestionImportEvents events = mock(QuestionImportEvents.class);
  final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
  final QuestionImportJobs worker =
      new QuestionImportJobs(
          imports, extractor, storage, questions, events, transactions, new ObjectMapper());
  final UUID id = UUID.randomUUID();
  final AtomicReference<QuestionImport> current = new AtomicReference<>();

  @BeforeEach
  void setup() {
    Instant now = Instant.now();
    current.set(
        new QuestionImport(
            id,
            UUID.randomUUID(),
            UUID.randomUUID(),
            "test.docx",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "source",
            UUID.randomUUID(),
            "hash",
            "docx-parser-v1",
            List.of(),
            now,
            ImportStatus.QUEUED,
            0,
            0,
            "{}",
            null,
            null,
            null,
            null,
            now));
    when(transactions.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
    when(imports.claim(eq(id), any()))
        .thenAnswer(
            a -> {
              QuestionImport b = current.get();
              if (b.status() != ImportStatus.QUEUED) return Optional.empty();
              QuestionImport claimed =
                  b.state(
                      ImportStatus.PROCESSING,
                      b.attempts() + 1,
                      b.manualRetries(),
                      null,
                      Instant.now().plusSeconds(120),
                      b.candidates(),
                      null,
                      null,
                      "{}");
              current.set(claimed);
              return Optional.of(claimed);
            });
    when(imports.lockInternal(id)).thenAnswer(a -> Optional.of(current.get()));
    when(imports.save(any()))
        .thenAnswer(
            a -> {
              QuestionImport b = a.getArgument(0);
              current.set(b);
              return b;
            });
    when(storage.get("source"))
        .thenAnswer(
            a ->
                new StoredObject(
                    new ByteArrayInputStream(new byte[] {1}), "application/octet-stream", 1));
  }

  @Test
  void transientFailuresRetryAtMostThreeTimesWithoutKafkaExceptions() {
    when(extractor.extract(any(), any(), any(), any()))
        .thenThrow(new IllegalStateException("temporary storage/provider failure"));
    worker.process(id);
    assertThat(current.get().status()).isEqualTo(ImportStatus.QUEUED);
    worker.process(id);
    assertThat(current.get().status()).isEqualTo(ImportStatus.QUEUED);
    worker.process(id);
    assertThat(current.get().status()).isEqualTo(ImportStatus.FAILED);
    assertThat(current.get().errorCode()).isEqualTo("INTERNAL");
    assertThat(current.get().attempts()).isEqualTo(3);
    worker.process(id);
    verify(extractor, times(3)).extract(any(), any(), any(), any());
    verify(events, times(2)).requested(any());
  }

  @Test
  void fileErrorsNeverAutoRetry() {
    when(extractor.extract(any(), any(), any(), any()))
        .thenThrow(new QuestionImportException("ARCHIVE_UNSAFE", "unsafe"));
    worker.process(id);
    assertThat(current.get().status()).isEqualTo(ImportStatus.FAILED);
    assertThat(current.get().attempts()).isEqualTo(1);
    verifyNoInteractions(events);
  }

  @Test
  void tooManyImagesIsPermanentAndPreservesItsCode() {
    when(extractor.extract(any(), any(), any(), any()))
        .thenThrow(new QuestionImportException("TOO_MANY_IMAGES", "too many images"));
    worker.process(id);
    assertThat(current.get().status()).isEqualTo(ImportStatus.FAILED);
    assertThat(current.get().errorCode()).isEqualTo("TOO_MANY_IMAGES");
    assertThat(current.get().attempts()).isEqualTo(1);
    verifyNoInteractions(events);
  }

  @Test
  void aStaleWorkerCannotOverwriteANewerAttempt() {
    when(extractor.extract(any(), any(), any(), any()))
        .thenAnswer(
            a -> {
              QuestionImport b = current.get();
              current.set(
                  b.state(
                      ImportStatus.PROCESSING,
                      b.attempts() + 1,
                      b.manualRetries(),
                      null,
                      Instant.now().plusSeconds(120),
                      b.candidates(),
                      null,
                      null,
                      "{}"));
              return new Extraction("test", List.of(QuestionImportServiceTests.candidate("stale")));
            });
    worker.process(id);
    assertThat(current.get().status()).isEqualTo(ImportStatus.PROCESSING);
    assertThat(current.get().attempts()).isEqualTo(2);
    assertThat(current.get().candidates()).isEmpty();
    verify(imports, never()).save(any());
  }
}
