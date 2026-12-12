package com.ems.teachmate.questionbank;

import static com.ems.teachmate.support.OpenApiResponses.assertMatches;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.questionbank.application.port.in.*;
import com.ems.teachmate.questionbank.application.port.in.QuestionImportUseCase.BulkResult;
import com.ems.teachmate.questionbank.application.port.out.*;
import com.ems.teachmate.questionbank.application.query.QuestionImportView;
import com.ems.teachmate.questionbank.application.service.*;
import com.ems.teachmate.questionbank.domain.exception.*;
import com.ems.teachmate.questionbank.domain.model.*;
import com.ems.teachmate.questionbank.infrastructure.extraction.DocxQuestionExtractor;
import com.ems.teachmate.questionbank.infrastructure.extraction.docx.DocxMediaExtractor;
import com.ems.teachmate.questionbank.infrastructure.jobs.QuestionImportSweeper;
import com.ems.teachmate.questionbank.infrastructure.messaging.kafka.QuestionImportKafkaConsumer;
import com.ems.teachmate.support.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.io.*;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.*;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.apache.poi.xwpf.usermodel.Document;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "teachmate.question.import.dispatch=kafka",
      "teachmate.question.import.sweep-delay=3600000"
    })
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class QuestionImportJobsTests {
  @Value("${local.server.port}")
  int port;

  @Autowired RecordingAccountMailer mail;
  @Autowired QuestionImportUseCase service;
  @Autowired QuestionImportJobs jobs;
  @Autowired QuestionImportPurge purge;
  @Autowired com.ems.teachmate.media.application.port.out.ObjectStorage storage;
  @Autowired QuestionImportStore store;
  @Autowired PlatformTransactionManager transactions;
  @Autowired JdbcTemplate jdbc;
  @Autowired ObjectMapper json;
  TenantContext teacher;
  String token;

  @BeforeEach
  void teacher() throws Exception {
    HttpResponse<String> response =
        TestAccounts.registerVerified(
            HttpClient.newHttpClient(),
            port,
            mail,
            "import-jobs-" + UUID.randomUUID() + "@example.test",
            "long-password-123",
            "TEACHING");
    token = json.readTree(response.body()).path("data").path("accessToken").asString();
    JsonNode user = json.readTree(response.body()).path("data").path("user");
    teacher =
        new TenantContext(
            UUID.fromString(user.path("memberships").get(0).path("workspaceId").asString()),
            UUID.fromString(user.path("id").asString()),
            "import-jobs-test");
  }

  @Test
  void retentionExpiresReviewAndReturnsGoneWithoutLosingEvidence() throws Exception {
    QuestionImportView batch = upload("Câu 1. Expire " + UUID.randomUUID());
    jobs.process(batch.id());
    QuestionImportView evidence = service.get(teacher, batch.id());
    jdbc.update(
        "update questionbank.question_imports set updated_at=now()-interval '31 days' where id=?",
        batch.id());
    // The global advisory lock must be respected even across independent transactions.
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            tx -> {
              assertThat(store.tryPurgeLock()).isTrue();
              try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
                try {
                  executor.submit(() -> purge.run()).get(10, TimeUnit.SECONDS);
                } catch (Exception exception) {
                  throw new AssertionError(exception);
                }
              }
              assertThat(service.get(teacher, batch.id()).sourcePurgedAt()).isNull();
            });
    purge.run();
    QuestionImportView purged = service.get(teacher, batch.id());
    assertThat(purged.status()).isEqualTo(ImportStatus.EXPIRED);
    assertThat(purged.sourcePurgedAt()).isNotNull();
    assertThat(purged.candidates()).isEqualTo(evidence.candidates());
    assertThat(purged.checkpoint()).isEqualTo(evidence.checkpoint());
    assertThat(storage.list("question-imports/" + teacher.tenantId() + "/" + batch.id() + "/"))
        .isEmpty();
    for (String path : List.of("source", "media/" + "a".repeat(64))) {
      HttpResponse<String> response =
          HttpClient.newHttpClient()
              .send(
                  HttpRequest.newBuilder(
                          URI.create(
                              "http://localhost:"
                                  + port
                                  + "/api/v1/question-imports/"
                                  + batch.id()
                                  + "/"
                                  + path))
                      .header("Authorization", "Bearer " + token)
                      .header("X-Tenant-Id", teacher.tenantId().toString())
                      .GET()
                      .build(),
                  BodyHandlers.ofString());
      assertThat(response.statusCode()).isEqualTo(410);
      assertThat(json.readTree(response.body()).path("code").asString())
          .isEqualTo("QUESTION_IMPORT_SOURCE_PURGED");
    }
    purge.run();
    assertThat(service.get(teacher, batch.id()).sourcePurgedAt())
        .isEqualTo(purged.sourcePurgedAt());
  }

  @Test
  void pdfRejectedWith415OverHttp() throws Exception {
    String boundary = "test-docx-only";
    String body =
        "--"
            + boundary
            + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"test.pdf\"\r\nContent-Type: application/pdf\r\n\r\n%PDF-1.7\r\n--"
            + boundary
            + "--\r\n";
    HttpRequest request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/question-imports"))
            .header("Authorization", "Bearer " + token)
            .header("X-Tenant-Id", teacher.tenantId().toString())
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .POST(BodyPublishers.ofString(body))
            .build();
    HttpResponse<String> response =
        HttpClient.newHttpClient().send(request, BodyHandlers.ofString());
    assertThat(response.statusCode()).isEqualTo(415);
    assertThat(json.readTree(response.body()).path("code").asString())
        .isEqualTo("UNSUPPORTED_FORMAT");
  }

  @Test
  void importActionsDoNotRequireUnusedIdempotencyHeaders() throws Exception {
    QuestionImportView failed = upload("No question labels");
    jobs.process(failed.id());
    HttpResponse<String> retried = postAction(failed.id(), "retry", null);
    assertMatches("retryQuestionImport", 200, retried);
    jobs.process(failed.id());
    QuestionImportView b =
        upload("PHẦN III\nCâu 1. Headerless " + UUID.randomUUID() + "\nĐáp án: 4\nCâu 2. Discard");
    jobs.process(b.id());
    HttpResponse<String> taxonomy =
        postAction(
            b.id(),
            "taxonomy",
            "{\"candidateIndexes\":[0],\"subject\":\"toan-12\",\"cognitiveLevel\":\"NHAN_BIET\",\"concepts\":[\"Số học\"]}");
    assertMatches("assignImportTaxonomy", 200, taxonomy);
    assertMatches("discardImportedQuestion", 200, postAction(b.id(), "candidates/1/discard", null));
    HttpResponse<String> verified =
        postAction(b.id(), "verifications", "{\"candidateIndexes\":[0]}");
    assertMatches("verifyImportedQuestions", 200, verified);
    assertThat(json.readTree(verified.body()).path("data").get(0).path("result").asString())
        .isEqualTo("VERIFIED");
    HttpResponse<String> replay = postAction(b.id(), "verifications", "{\"candidateIndexes\":[0]}");
    assertThat(json.readTree(replay.body()).path("data").get(0).path("result").asString())
        .isEqualTo("ALREADY_VERIFIED");
  }

  @Test
  void bulkSavesTheOriginalOfADuplicatePairExactlyOnce() throws Exception {
    String content = "Pair " + UUID.randomUUID();
    QuestionImportView b =
        upload("PHẦN III\nCâu 1. " + content + "\nĐáp án: 4\nCâu 2. " + content + "\nĐáp án: 4");
    jobs.process(b.id());
    assertThat(service.get(teacher, b.id()).candidates().get(1).duplicateOf())
        .isEqualTo("candidate:0");
    service.taxonomy(
        teacher, b.id(), List.of(0, 1), "toan-12", CognitiveLevel.NHAN_BIET, List.of("Số học"));
    List<BulkResult> result = service.verifyMany(teacher, b.id(), List.of(0, 1));
    assertThat(result)
        .extracting(BulkResult::result)
        .containsExactly("VERIFIED", "SKIPPED_DUPLICATE");
    assertThat(
            jdbc.queryForObject(
                "select count(*) from questionbank.questions where import_batch=?",
                Integer.class,
                b.id().toString()))
        .isEqualTo(1);
    assertThat(service.discard(teacher, b.id(), 1).status()).isEqualTo(ImportStatus.COMPLETED);
  }

  @Test
  void importQuotaLockDoesNotLockTheIdentityAccount() {
    try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
      new TransactionTemplate(transactions)
          .executeWithoutResult(
              s -> {
                store.lockOwner(teacher.accountId());
                Future<UUID> other =
                    executor.submit(
                        () ->
                            new TransactionTemplate(transactions)
                                .execute(
                                    t ->
                                        jdbc.queryForObject(
                                            "select id from identity.accounts where id=? for update nowait",
                                            UUID.class,
                                            teacher.accountId())));
                try {
                  assertThat(other.get(3, TimeUnit.SECONDS)).isEqualTo(teacher.accountId());
                } catch (Exception e) {
                  throw new AssertionError("Import quota lock must not lock identity.accounts", e);
                }
              });
    }
  }

  private HttpResponse<String> postAction(UUID id, String action, String body) throws Exception {
    HttpRequest request =
        HttpRequest.newBuilder(
                URI.create(
                    "http://localhost:" + port + "/api/v1/question-imports/" + id + "/" + action))
            .header("Authorization", "Bearer " + token)
            .header("X-Tenant-Id", teacher.tenantId().toString())
            .header("Content-Type", "application/json")
            .POST(BodyPublishers.ofString(body == null ? "" : body))
            .build();
    return HttpClient.newHttpClient().send(request, BodyHandlers.ofString());
  }

  @Test
  void queuedToReviewToCompletedWithPerCandidatePartialSuccess() throws Exception {
    QuestionImportView b =
        upload(
            "PHẦN III\nCâu 1. Unique one "
                + UUID.randomUUID()
                + "\nĐáp án: 4\nCâu 2. Missing answer\nCâu 3. Discard");
    assertThat(b.status()).isEqualTo(ImportStatus.QUEUED);
    jobs.process(b.id());
    QuestionImportView reviewed = service.get(teacher, b.id());
    assertThat(reviewed.status()).isEqualTo(ImportStatus.REVIEW_REQUIRED);
    assertThat(reviewed.attempts()).isEqualTo(1);
    service.taxonomy(
        teacher, b.id(), List.of(0, 1), "toan-12", CognitiveLevel.NHAN_BIET, List.of("Số học"));
    List<BulkResult> results = service.verifyMany(teacher, b.id(), List.of(0, 1));
    assertThat(results)
        .extracting(BulkResult::result)
        .containsExactly("VERIFIED", "SKIPPED_UNRESOLVED");
    UUID saved = results.getFirst().questionId();
    assertThat(
            jdbc.queryForObject(
                "select lifecycle from questionbank.questions where id=?", String.class, saved))
        .isEqualTo("DRAFT");
    service.discard(teacher, b.id(), 1);
    assertThat(service.discard(teacher, b.id(), 2).status()).isEqualTo(ImportStatus.COMPLETED);
    assertThat(service.verifyMany(teacher, b.id(), List.of(0)).getFirst().result())
        .isEqualTo("ALREADY_VERIFIED");
  }

  @Test
  void duplicateKafkaDeliveryDoesNotReparseAndLocalDispatchWorks() throws Exception {
    QuestionImportView b = upload("Câu 1. Local dispatch");
    try (AutoCloseable ignored =
        new AutoCloseable() {
          public void close() {}
        }) {
      QuestionImportSweeper sweep = new QuestionImportSweeper(jobs, "local", false, 2);
      try {
        sweep.dispatch();
        for (int i = 0;
            i < 100 && service.get(teacher, b.id()).status() != ImportStatus.REVIEW_REQUIRED;
            i++) {
          // Simulate subsequent polling ticks, including older queued fixtures.
          if (i > 0 && i % 40 == 0) sweep.dispatch();
          Thread.sleep(50);
        }
      } finally {
        sweep.close();
      }
    }
    assertThat(service.get(teacher, b.id()).status()).isEqualTo(ImportStatus.REVIEW_REQUIRED);
    QuestionImportKafkaConsumer consumer = new QuestionImportKafkaConsumer(json, jobs);
    String envelope =
        json.writeValueAsString(
            Map.of(
                "eventType",
                "question-import.requested",
                "payload",
                Map.of("importId", b.id().toString())));
    consumer.consume(envelope);
    consumer.consume(envelope);
    assertThat(service.get(teacher, b.id()).attempts()).isEqualTo(1);
  }

  @Test
  void expiredLeaseRetriesThreeTimesThenFailsAndManualRetryPreservesVerified() throws Exception {
    QuestionImportView b =
        upload("PHẦN III\nCâu 1. Retry keep " + UUID.randomUUID() + "\nĐáp án: 4");
    jobs.process(b.id());
    service.taxonomy(
        teacher, b.id(), List.of(0), "toan-12", CognitiveLevel.NHAN_BIET, List.of("Số học"));
    UUID saved = service.verifyMany(teacher, b.id(), List.of(0)).getFirst().questionId();
    for (int attempt = 1; attempt <= 3; attempt++) {
      jdbc.update(
          "update questionbank.question_imports set status='PROCESSING',attempts=?,lease_until=now()-interval '3 minutes' where id=?",
          attempt,
          b.id());
      jobs.reap();
      assertThat(service.get(teacher, b.id()).status())
          .isEqualTo(attempt < 3 ? ImportStatus.QUEUED : ImportStatus.FAILED);
    }
    assertThat(service.get(teacher, b.id()).errorCode()).isEqualTo("TIMEOUT");
    assertThat(service.retry(teacher, b.id()).manualRetries()).isEqualTo(1);
    jobs.process(b.id());
    assertThat(service.get(teacher, b.id()).candidates().getFirst().savedQuestionId())
        .isEqualTo(saved);
  }

  @Test
  void quotaAndOwnerIsolationAndBusinessFailure() throws Exception {
    QuestionImportView b = upload("No question labels");
    jobs.process(b.id());
    assertThat(service.get(teacher, b.id()).status()).isEqualTo(ImportStatus.FAILED);
    assertThat(service.get(teacher, b.id()).attempts()).isEqualTo(1);
    assertThat(service.get(teacher, b.id()).errorCode()).isEqualTo("NO_QUESTIONS_FOUND");
    for (int i = 0; i < 5; i++) upload("Câu 1. Quota");
    assertThatThrownBy(() -> upload("Câu 1. Sixth"))
        .isInstanceOfSatisfying(
            QuestionImportException.class,
            e -> assertThat(e.code()).isEqualTo("IMPORT_QUOTA_EXCEEDED"));
    Optional<QuestionImport> otherOwner =
        new TransactionTemplate(transactions)
            .execute(s -> store.find(teacher.tenantId(), UUID.randomUUID(), b.id(), false));
    assertThat(otherOwner).isEmpty();
    Optional<QuestionImport> otherTenant =
        new TransactionTemplate(transactions)
            .execute(s -> store.find(UUID.randomUUID(), teacher.accountId(), b.id(), false));
    assertThat(otherTenant).isEmpty();
  }

  @Test
  void embeddedImagesArePromotedOnlyWhenVerified() throws Exception {
    byte[] png =
        Base64.getDecoder()
            .decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aC1cAAAAASUVORK5CYII=");
    byte[] bytes;
    try (XWPFDocument doc = new XWPFDocument()) {
      DocxQuestionExtractorTests.paragraph(doc, "PHẦN III");
      XWPFParagraph p = doc.createParagraph();
      p.createRun().setText("Câu 1. Image " + UUID.randomUUID());
      p.createRun()
          .addPicture(new ByteArrayInputStream(png), Document.PICTURE_TYPE_PNG, "x.png", 100, 100);
      DocxQuestionExtractorTests.paragraph(doc, "Đáp án: 4");
      bytes = DocxQuestionExtractorTests.bytes(doc);
    }
    QuestionImportView b =
        service.extract(
            teacher, bytes, "image.docx", DocxQuestionExtractor.DOCX, UUID.randomUUID());
    jobs.process(b.id());
    ExtractedQuestion q = service.get(teacher, b.id()).candidates().getFirst();
    assertThat(q.content()).contains("/question-imports/" + b.id() + "/media/");
    String hash = DocxMediaExtractor.hash(png);
    try (InputStream content = service.media(teacher, b.id(), hash).content()) {
      assertThat(content.readAllBytes()).isEqualTo(png);
    }
    HttpRequest mediaRequest =
        HttpRequest.newBuilder(
                URI.create(
                    "http://localhost:"
                        + port
                        + "/api/v1/question-imports/"
                        + b.id()
                        + "/media/"
                        + hash))
            .header("Authorization", "Bearer " + token)
            .header("X-Tenant-Id", teacher.tenantId().toString())
            .GET()
            .build();
    HttpResponse<byte[]> media =
        HttpClient.newHttpClient().send(mediaRequest, BodyHandlers.ofByteArray());
    assertMatches("getQuestionImportMedia", 200, media);
    assertThat(media.body()).isEqualTo(png);
    service.taxonomy(
        teacher, b.id(), List.of(0), "toan-12", CognitiveLevel.NHAN_BIET, List.of("Số học"));
    List<BulkResult> results = service.verifyMany(teacher, b.id(), List.of(0));
    assertThat(results.getFirst().result()).isEqualTo("VERIFIED");
    assertThat(
            jdbc.queryForObject(
                "select content from questionbank.questions where id=?",
                String.class,
                results.getFirst().questionId()))
        .contains("/media/question-images/")
        .doesNotContain("import-media://");
    String savedContent =
        jdbc.queryForObject(
            "select content from questionbank.questions where id=?",
            String.class,
            results.getFirst().questionId());
    List<String> promoted = storage.list("question-image/");
    assertThat(promoted).isNotEmpty();
    jdbc.update(
        "update questionbank.question_imports set completed_at=now()-interval '31 days' where id=?",
        b.id());
    purge.run();
    assertThat(service.get(teacher, b.id()).sourcePurgedAt()).isNotNull();
    assertThat(service.get(teacher, b.id()).candidates().getFirst().savedQuestionId())
        .isEqualTo(results.getFirst().questionId());
    assertThat(storage.list("question-image/")).containsAll(promoted);
    assertThat(
            jdbc.queryForObject(
                "select content from questionbank.questions where id=?",
                String.class,
                results.getFirst().questionId()))
        .isEqualTo(savedContent);
  }

  QuestionImportView upload(String text) throws Exception {
    return service.extract(
        teacher,
        DocxQuestionExtractorTests.docx(text),
        "test.docx",
        DocxQuestionExtractor.DOCX,
        UUID.randomUUID());
  }
}
