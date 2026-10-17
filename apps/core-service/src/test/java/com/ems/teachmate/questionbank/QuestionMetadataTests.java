package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.identity.domain.model.MembershipStatus;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.MembershipEntity;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.repository.JpaAccountRepository;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.repository.JpaMembershipRepository;
import com.ems.teachmate.questionbank.application.port.in.QuestionSnapshotUseCase;
import com.ems.teachmate.questionbank.domain.exception.QuestionNotFoundException;
import com.ems.teachmate.questionbank.domain.exception.QuestionNotReadyException;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionAttemptUsageEntity;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionPublicationEntity;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionRevisionEntity;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionStatisticsEntity;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository.JpaQuestionAttemptUsageRepository;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository.JpaQuestionPublicationRepository;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository.JpaQuestionRepository;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository.JpaQuestionRevisionRepository;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository.JpaQuestionStatisticsRepository;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.persistence.EntityManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.Builder;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class QuestionMetadataTests {
  @Value("${local.server.port}")
  int port;

  @Autowired ObjectMapper json;
  @Autowired JpaQuestionStatisticsRepository statistics;
  @Autowired JpaQuestionPublicationRepository publications;
  @Autowired JpaQuestionRevisionRepository revisions;
  @Autowired JpaQuestionAttemptUsageRepository usages;
  @Autowired JpaQuestionRepository questions;
  @Autowired JpaAccountRepository accounts;
  @Autowired JpaMembershipRepository memberships;
  @Autowired EntityManager entityManager;
  @Autowired TransactionTemplate transactions;
  @Autowired QuestionSnapshotUseCase snapshots;

  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void teacherCanCreateSearchViewAndUpdateQuestionMetadata() throws Exception {
    String email = "question-author-" + UUID.randomUUID() + "@example.test";
    Session teacher = registerTeacher(email);
    HttpResponse<String> created =
        send(
            "POST",
            "/api/v1/questions",
            """
            {"content":"  Đạo hàm của x² là gì?  ","type":"MULTIPLE_CHOICE",\
            "answerItems":[{"itemKey":"A","content":"2x","correct":true},{"itemKey":"B","content":"x","correct":false},{"itemKey":"C","content":"x²","correct":false},{"itemKey":"D","content":"2","correct":false}],\
            "subject":"Toán","expectedTimeSeconds":45,"cognitiveLevel":"VAN_DUNG",\
            "lifecycle":"READY","visibility":"PLATFORM","source":" Đề minh họa ",\
            "sourceDocument":"Tài liệu Bộ GDĐT","sourceVersion":"2026.1","sourceExam":"Đề minh họa 2026",\
            "importBatch":"batch-2026-01","sourcePage":12,\
            "concepts":["Đạo hàm","đạo hàm"," Hàm số "]}
            """,
            teacher);

    assertThat(created.statusCode()).isEqualTo(201);
    JsonNode question = json.readTree(created.body()).path("data");
    String questionId = question.path("id").asString();
    assertThat(question.path("workspaceId").asString()).isEqualTo(teacher.tenantId());
    assertThat(question.path("authorEmail").asString()).isEqualTo(email);
    assertThat(question.path("content").asString()).isEqualTo("Đạo hàm của x² là gì?");
    assertThat(question.path("type").asString()).isEqualTo("MULTIPLE_CHOICE");
    assertThat(question.path("subject").asString()).isEqualTo("Toán");
    assertThat(question.path("lifecycle").asString()).isEqualTo("READY");
    assertThat(question.path("quality").asString()).isEqualTo("INSUFFICIENT_DATA");
    assertThat(question.path("exposure").asString()).isEqualTo("UNUSED");
    assertThat(question.path("source").asString()).isEqualTo("Đề minh họa");
    assertThat(question.path("visibility").asString()).isEqualTo("PLATFORM");
    assertThat(question.path("sourceDocument").asString()).isEqualTo("Tài liệu Bộ GDĐT");
    assertThat(question.path("sourceVersion").asString()).isEqualTo("2026.1");
    assertThat(question.path("sourcePage").asInt()).isEqualTo(12);
    assertThat(question.path("version").asInt()).isEqualTo(1);
    assertThat(question.path("concepts").toString()).contains("Đạo hàm", "Hàm số");
    assertThat(question.path("concepts").size()).isEqualTo(2);
    assertThat(question.path("statistics").path("difficulty").asString())
        .isEqualTo("INSUFFICIENT_DATA");
    assertThat(question.path("statistics").path("sampleSize").asInt()).isZero();

    HttpResponse<String> search =
        send(
            "GET",
            "/api/v1/questions?q=%C4%91%E1%BA%A1o&subject=To%C3%A1n&concept=%C4%90%E1%BA%A1o+h%C3%A0m&difficulty=INSUFFICIENT_DATA&cognitiveLevel=VAN_DUNG&lifecycle=READY&quality=INSUFFICIENT_DATA&exposure=UNUSED&visibility=PLATFORM",
            null,
            teacher);
    assertThat(search.statusCode()).isEqualTo(200);
    JsonNode page = json.readTree(search.body()).path("data");
    assertThat(page.path("items").size()).isEqualTo(1);
    assertThat(page.path("totalItems").asLong()).isEqualTo(1);
    assertThat(page.path("page").asInt()).isZero();
    assertThat(page.path("size").asInt()).isEqualTo(20);

    QuestionStatisticsEntity statistic = new QuestionStatisticsEntity();
    statistic.setQuestionId(UUID.fromString(questionId));
    statistic.setSampleSize(30);
    statistic.setCorrectCount(10);
    statistic.setCorrectRate(0.333333);
    statistic.setDifficultyIndex(0.333333);
    statistic.setUpdatedAt(Instant.now());
    statistics.saveAndFlush(statistic);
    HttpResponse<String> empiricalSearch =
        send(
            "GET",
            "/api/v1/questions?difficulty=HARD&quality=SUFFICIENT_SAMPLE&exposure=USED",
            null,
            teacher);
    assertThat(empiricalSearch.statusCode()).isEqualTo(200);
    assertThat(json.readTree(empiricalSearch.body()).path("data").path("items").size())
        .isEqualTo(1);

    UUID assessmentId = UUID.randomUUID();
    UUID attemptId = UUID.randomUUID();
    TenantContext context =
        new TenantContext(
            UUID.fromString(teacher.tenantId()),
            UUID.fromString(question.path("authorId").asString()),
            "snapshot-test");
    snapshots.publish(context, assessmentId, UUID.fromString(questionId), 1);
    snapshots.publish(context, assessmentId, UUID.fromString(questionId), 1);
    snapshots.recordAttempt(context, assessmentId, attemptId, UUID.fromString(questionId));
    snapshots.recordAttempt(context, assessmentId, attemptId, UUID.fromString(questionId));

    HttpResponse<String> updated =
        send(
            "PATCH",
            "/api/v1/questions/" + questionId,
            """
            {"content":"Đạo hàm của x² là gì?","type":"SHORT_ANSWER",\
            "answerItems":[],"shortAnswer":"2","shortAnswerMaxLength":4,\
            "subject":"Toán","expectedTimeSeconds":60,"cognitiveLevel":"VAN_DUNG_CAO",\
            "lifecycle":"ARCHIVED","source":"SGK Toán 12","expectedVersion":1,\
            "concepts":["Đạo hàm"]}
            """,
            teacher);
    assertThat(updated.statusCode()).isEqualTo(200);
    assertThat(json.readTree(updated.body()).path("data").path("authorEmail").asString())
        .isEqualTo(email);
    assertThat(json.readTree(updated.body()).path("data").path("version").asInt()).isEqualTo(2);

    assertThat(snapshots.published(context, assessmentId, UUID.fromString(questionId)).type())
        .isEqualTo(QuestionType.MULTIPLE_CHOICE);
    HttpResponse<String> historical =
        send("GET", "/api/v1/questions/" + questionId + "/versions/1", null, teacher);
    assertThat(historical.statusCode()).isEqualTo(200);
    JsonNode old = json.readTree(historical.body()).path("data");
    assertThat(old.path("type").asString()).isEqualTo("MULTIPLE_CHOICE");
    assertThat(old.path("answerItems").get(0).path("correct").asBoolean()).isTrue();
    assertThat(old.path("version").asInt()).isEqualTo(1);
    UUID workspaceId = UUID.fromString(teacher.tenantId());
    UUID questionUuid = UUID.fromString(questionId);
    QuestionPublicationEntity.Key publicationKey =
        new QuestionPublicationEntity.Key(workspaceId, assessmentId, questionUuid);
    QuestionAttemptUsageEntity.Key usageKey =
        new QuestionAttemptUsageEntity.Key(workspaceId, attemptId, questionUuid);
    QuestionRevisionEntity.Key revisionKey =
        new QuestionRevisionEntity.Key(workspaceId, questionUuid, 1);
    QuestionPublicationEntity invalidPublication = new QuestionPublicationEntity();
    invalidPublication.setWorkspaceId(workspaceId);
    invalidPublication.setAssessmentId(UUID.randomUUID());
    invalidPublication.setQuestionId(questionUuid);
    invalidPublication.setVersion(2);
    assertThatThrownBy(() -> publications.saveAndFlush(invalidPublication))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(
            () ->
                snapshots.recordAttempt(
                    context, UUID.randomUUID(), UUID.randomUUID(), questionUuid))
        .isInstanceOf(QuestionNotFoundException.class);
    QuestionPublicationEntity pinned = publications.findById(publicationKey).orElseThrow();
    pinned.setVersion(2);
    assertThatThrownBy(() -> publications.saveAndFlush(pinned))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(() -> usages.deleteById(usageKey)).isInstanceOf(DataAccessException.class);
    assertThat(usages.findById(usageKey).orElseThrow().getVersion()).isEqualTo(1);
    assertThatThrownBy(() -> snapshots.publish(context, assessmentId, questionUuid, 2))
        .isInstanceOf(QuestionNotReadyException.class);
    QuestionRevisionEntity original = revisions.findById(revisionKey).orElseThrow();
    original.setSnapshot("{}");
    assertThatThrownBy(() -> revisions.saveAndFlush(original))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(() -> revisions.deleteById(revisionKey))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(() -> questions.deleteById(questionUuid))
        .isInstanceOf(DataAccessException.class);

    HttpResponse<String> audit =
        send("GET", "/api/v1/questions/" + questionId + "/audit", null, teacher);
    assertThat(audit.statusCode()).isEqualTo(200);
    assertThat(json.readTree(audit.body()).path("data").size()).isEqualTo(2);
    assertThat(json.readTree(audit.body()).path("data").get(0).path("version").asInt())
        .isEqualTo(2);

    HttpResponse<String> detail = send("GET", "/api/v1/questions/" + questionId, null, teacher);
    assertThat(detail.statusCode()).isEqualTo(200);
    assertThat(detail.body()).contains("SGK Toán 12", "VAN_DUNG_CAO");
  }

  @Test
  void questionReferencesAreHiddenAcrossTenants() throws Exception {
    Session first = registerTeacher("question-a-" + UUID.randomUUID() + "@example.test");
    Session second = registerTeacher("question-b-" + UUID.randomUUID() + "@example.test");
    HttpResponse<String> created =
        send(
            "POST",
            "/api/v1/questions",
            """
            {"content":"Câu hỏi riêng tenant A","type":"ESSAY",\
            "gradingGuide":"Chấm theo nội dung trình bày.",\
            "subject":"Ngữ văn","expectedTimeSeconds":90,"cognitiveLevel":"VAN_DUNG_CAO",\
            "lifecycle":"DRAFT","concepts":[]}
            """,
            first);
    String questionId = json.readTree(created.body()).path("data").path("id").asString();

    HttpResponse<String> idor = send("GET", "/api/v1/questions/" + questionId, null, second);
    assertThat(idor.statusCode()).isEqualTo(404);
    assertThat(idor.body()).doesNotContain("Câu hỏi riêng tenant A", first.tenantId());
    assertThat(
            send("GET", "/api/v1/questions/" + questionId + "/versions/1", null, second)
                .statusCode())
        .isEqualTo(404);
    assertThat(send("GET", "/api/v1/questions/" + questionId + "/audit", null, second).statusCode())
        .isEqualTo(404);
  }

  @Test
  void privateQuestionsAreHiddenFromWorkspacePeersUntilShared() throws Exception {
    Session author = registerTeacher("ownership-author-" + UUID.randomUUID() + "@example.test");
    String peerEmail = "ownership-peer-" + UUID.randomUUID() + "@example.test";
    registerTeacher(peerEmail);
    MembershipEntity membership = new MembershipEntity();
    membership.setId(UUID.randomUUID());
    membership.setAccountId(accounts.findByEmail(peerEmail).orElseThrow().getId());
    membership.setWorkspaceId(UUID.fromString(author.tenantId()));
    membership.setRole("TEACHER");
    membership.setStatus(MembershipStatus.ACTIVE);
    membership.setCreatedAt(Instant.now());
    memberships.saveAndFlush(membership);
    Session peer = loginTeacher(peerEmail, author.tenantId());
    String input =
        """
        {"content":"Ownership test","type":"ESSAY","gradingGuide":"Guide",\
        "subject":"Toán","expectedTimeSeconds":60,"cognitiveLevel":"NHAN_BIET",\
        "visibility":"PRIVATE","sourceDocument":"Document","sourcePage":7,"concepts":[]}
        """;
    HttpResponse<String> created = send("POST", "/api/v1/questions", input, author);
    assertThat(created.statusCode()).isEqualTo(201);
    String id = json.readTree(created.body()).path("data").path("id").asString();
    assertThat(send("GET", "/api/v1/questions/" + id, null, peer).statusCode()).isEqualTo(404);
    assertThat(send("GET", "/api/v1/questions/" + id + "/audit", null, peer).statusCode())
        .isEqualTo(404);
    HttpResponse<String> deniedRevision =
        send("GET", "/api/v1/questions/" + id + "/versions/1", null, peer);
    assertThat(deniedRevision.statusCode()).isEqualTo(404);
    assertThat(deniedRevision.headers().firstValue("Content-Type").orElse(""))
        .contains("application/problem+json");
    assertThat(json.readTree(deniedRevision.body()).path("code").asString())
        .isEqualTo("QUESTION_NOT_FOUND");
    assertThat(json.readTree(deniedRevision.body()).path("correlationId").asString()).isNotBlank();
    HttpResponse<String> hidden = send("GET", "/api/v1/questions?visibility=PRIVATE", null, peer);
    assertThat(hidden.statusCode()).isEqualTo(200);
    assertThat(json.readTree(hidden.body()).path("data").path("totalItems").asLong()).isZero();
    assertThat(send("PATCH", "/api/v1/questions/" + id, input, peer).statusCode()).isEqualTo(404);

    String sharedInput =
        input
            .replace("PRIVATE", "ORGANIZATION")
            .replace("\"concepts\":[]", "\"expectedVersion\":1,\"concepts\":[]");
    assertThat(send("PATCH", "/api/v1/questions/" + id, sharedInput, author).statusCode())
        .isEqualTo(200);
    assertThat(send("GET", "/api/v1/questions/" + id, null, peer).statusCode()).isEqualTo(200);
    assertThat(send("PATCH", "/api/v1/questions/" + id, sharedInput, peer).statusCode())
        .isEqualTo(403);
    HttpResponse<String> visible =
        send("GET", "/api/v1/questions?visibility=ORGANIZATION", null, peer);
    assertThat(json.readTree(visible.body()).path("data").path("totalItems").asLong()).isEqualTo(1);

    assertThat(send("GET", "/api/v1/questions/" + id + "/versions/1", null, peer).statusCode())
        .isEqualTo(404);
    assertThat(send("GET", "/api/v1/questions/" + id + "/versions/2", null, peer).statusCode())
        .isEqualTo(200);
    HttpResponse<String> history = send("GET", "/api/v1/questions/" + id + "/audit", null, peer);
    assertThat(history.statusCode()).isEqualTo(200);
    assertThat(json.readTree(history.body()).path("data").size()).isEqualTo(2);
    assertThat(json.readTree(history.body()).path("data").get(1).path("sourcePage").asInt())
        .isEqualTo(7);
    HttpResponse<String> stale = send("PATCH", "/api/v1/questions/" + id, sharedInput, author);
    assertThat(stale.statusCode()).isEqualTo(409);
    assertThat(json.readTree(stale.body()).path("code").asString())
        .isEqualTo("QUESTION_VERSION_CONFLICT");
    HttpResponse<String> invalidPage =
        send(
            "PATCH",
            "/api/v1/questions/" + id,
            sharedInput
                .replace("\"sourcePage\":7", "\"sourcePage\":0")
                .replace("\"expectedVersion\":1", "\"expectedVersion\":2"),
            author);
    assertThat(invalidPage.statusCode()).isEqualTo(422);
    assertThat(
            json.readTree(send("GET", "/api/v1/questions/" + id + "/audit", null, author).body())
                .path("data")
                .size())
        .isEqualTo(2);

    membership.setStatus(MembershipStatus.SUSPENDED);
    memberships.saveAndFlush(membership);
    assertThat(send("GET", "/api/v1/questions/" + id, null, peer).statusCode()).isEqualTo(403);
  }

  @Test
  void teacherCannotSelfAssignLicensedVisibility() throws Exception {
    Session teacher = registerTeacher("licensed-" + UUID.randomUUID() + "@example.test");
    HttpResponse<String> response =
        send(
            "POST",
            "/api/v1/questions",
            """
            {"content":"Licensed content","type":"ESSAY","gradingGuide":"Guide",\
            "subject":"Toán","expectedTimeSeconds":60,"cognitiveLevel":"NHAN_BIET",\
            "visibility":"LICENSED","concepts":[]}
            """,
            teacher);
    assertThat(response.statusCode()).isEqualTo(422);
    assertThat(json.readTree(response.body()).path("code").asString())
        .isEqualTo("LICENSE_ENTITLEMENT_REQUIRED");
  }

  @Test
  void concurrentUpdates_onlyOneSucceeds() throws Exception {
    Session teacher = registerTeacher("concurrent-" + UUID.randomUUID() + "@example.test");
    String questionId = createQuestionAtVersionFive(teacher);
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch start = new CountDownLatch(1);

    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      Future<HttpResponse<String>> first =
          executor.submit(
              () -> {
                ready.countDown();
                start.await();
                return send(
                    "PATCH",
                    "/api/v1/questions/" + questionId,
                    essayPayload("Concurrent A", "source-A", 5),
                    teacher);
              });
      Future<HttpResponse<String>> second =
          executor.submit(
              () -> {
                ready.countDown();
                start.await();
                return send(
                    "PATCH",
                    "/api/v1/questions/" + questionId,
                    essayPayload("Concurrent B", "source-B", 5),
                    teacher);
              });

      assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
      start.countDown();
      List<HttpResponse<String>> responses =
          List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
      assertThat(responses)
          .extracting(HttpResponse::statusCode)
          .containsExactlyInAnyOrder(200, 409);
      HttpResponse<String> conflict =
          responses.stream()
              .filter(response -> response.statusCode() == 409)
              .findFirst()
              .orElseThrow();
      assertThat(json.readTree(conflict.body()).path("code").asString())
          .isEqualTo("QUESTION_VERSION_CONFLICT");
      HttpResponse<String> successful =
          responses.stream()
              .filter(response -> response.statusCode() == 200)
              .findFirst()
              .orElseThrow();
      JsonNode successfulQuestion = json.readTree(successful.body()).path("data");

      JsonNode persisted =
          json.readTree(send("GET", "/api/v1/questions/" + questionId, null, teacher).body())
              .path("data");
      assertThat(persisted.path("version").asInt()).isEqualTo(6);
      assertThat(persisted.path("content").asString())
          .isEqualTo(successfulQuestion.path("content").asString());
      assertThat(persisted.path("sourceDocument").asString())
          .isEqualTo(successfulQuestion.path("sourceDocument").asString());
      assertThat(persisted.path("content").asString().endsWith("A"))
          .isEqualTo(persisted.path("sourceDocument").asString().endsWith("A"));

      JsonNode audit =
          json.readTree(
                  send("GET", "/api/v1/questions/" + questionId + "/audit", null, teacher).body())
              .path("data");
      assertThat(audit.size()).isEqualTo(6);
      assertThat(audit.get(0).path("action").asString()).isEqualTo("UPDATED");
      assertThat(audit.get(0).path("version").asInt()).isEqualTo(6);
    }
  }

  @Test
  void auditInsertFailure_rollsBackQuestionUpdate() throws Exception {
    Session teacher = registerTeacher("audit-rollback-" + UUID.randomUUID() + "@example.test");
    String questionId = createQuestionAtVersionFive(teacher);
    executeDatabaseDdl(
        """
        CREATE OR REPLACE FUNCTION questionbank.fail_updated_question_audit()
        RETURNS trigger LANGUAGE plpgsql AS $$
        BEGIN
          RAISE EXCEPTION 'intentional audit failure for integration test';
        END;
        $$
        """);
    executeDatabaseDdl(
        """
        CREATE TRIGGER fail_updated_question_audit
        BEFORE INSERT ON questionbank.question_audit
        FOR EACH ROW WHEN (NEW.action = 'UPDATED')
        EXECUTE FUNCTION questionbank.fail_updated_question_audit()
        """);

    HttpResponse<String> failed;
    try {
      failed =
          send(
              "PATCH",
              "/api/v1/questions/" + questionId,
              essayPayload("Must roll back", "rollback-source", 5),
              teacher);
    } finally {
      executeDatabaseDdl(
          "DROP TRIGGER IF EXISTS fail_updated_question_audit ON questionbank.question_audit");
      executeDatabaseDdl("DROP FUNCTION IF EXISTS questionbank.fail_updated_question_audit()");
    }

    assertThat(failed.statusCode()).isEqualTo(500);
    assertThat(json.readTree(failed.body()).path("code").asString()).isEqualTo("INTERNAL_ERROR");
    assertThat(failed.body())
        .doesNotContain("intentional audit failure", "SQLException", "question_audit");
    JsonNode rolledBack =
        json.readTree(send("GET", "/api/v1/questions/" + questionId, null, teacher).body())
            .path("data");
    assertThat(rolledBack.path("version").asInt()).isEqualTo(5);
    assertThat(
            revisions.countByWorkspaceIdAndQuestionId(
                UUID.fromString(teacher.tenantId()), UUID.fromString(questionId)))
        .isEqualTo(5);
    assertThat(rolledBack.path("content").asString()).isEqualTo("Baseline v5");
    assertThat(rolledBack.path("sourceDocument").asString()).isEqualTo("baseline-source-v5");
    assertThat(
            json.readTree(
                    send("GET", "/api/v1/questions/" + questionId + "/audit", null, teacher).body())
                .path("data")
                .size())
        .isEqualTo(5);

    HttpResponse<String> recovered =
        send(
            "PATCH",
            "/api/v1/questions/" + questionId,
            essayPayload("Recovered", "recovered-source", 5),
            teacher);
    assertThat(recovered.statusCode()).isEqualTo(200);
    assertThat(json.readTree(recovered.body()).path("data").path("version").asInt()).isEqualTo(6);
    assertThat(
            json.readTree(
                    send("GET", "/api/v1/questions/" + questionId + "/audit", null, teacher).body())
                .path("data")
                .size())
        .isEqualTo(6);
  }

  @Test
  void rejectsInvalidMetadataWithVietnameseFieldErrors() throws Exception {
    Session teacher = registerTeacher("question-validation-" + UUID.randomUUID() + "@example.test");
    HttpResponse<String> response =
        send(
            "POST",
            "/api/v1/questions",
            """
            {"content":" ","type":"SHORT_ANSWER","shortAnswer":"12345",\
            "shortAnswerMaxLength":4,"subject":" ","expectedTimeSeconds":5,\
            "cognitiveLevel":"NHAN_BIET","lifecycle":"DRAFT","concepts":[]}
            """,
            teacher);

    assertThat(response.statusCode()).isEqualTo(422);
    JsonNode body = json.readTree(response.body());
    assertThat(body.path("code").asString()).isEqualTo("VALIDATION_ERROR");
    assertThat(body.path("errors").toString())
        .contains("/content", "/subject", "/expectedTimeSeconds", "không hợp lệ");
  }

  // DDL is needed only to inject a real database failure and verify transaction rollback.
  private void executeDatabaseDdl(String sql) {
    transactions.executeWithoutResult(
        status -> entityManager.createNativeQuery(sql).executeUpdate());
  }

  private Session registerTeacher(String email) throws Exception {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/register"))
            .header("Content-Type", "application/json")
            .POST(
                HttpRequest.BodyPublishers.ofString(
                    "{\"email\":\""
                        + email
                        + "\",\"password\":\"long-test-password-123\",\"intent\":\"TEACHING\"}"))
            .build();
    HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
    assertThat(response.statusCode()).isEqualTo(201);
    JsonNode data = json.readTree(response.body()).path("data");
    return new Session(
        data.path("accessToken").asString(),
        data.path("user").path("memberships").get(0).path("workspaceId").asString());
  }

  private String createQuestionAtVersionFive(Session teacher) throws Exception {
    HttpResponse<String> created =
        send(
            "POST",
            "/api/v1/questions",
            essayPayload("Baseline v1", "baseline-source-v1", null),
            teacher);
    assertThat(created.statusCode()).isEqualTo(201);
    String questionId = json.readTree(created.body()).path("data").path("id").asString();
    for (int version = 1; version < 5; version++) {
      int nextVersion = version + 1;
      HttpResponse<String> updated =
          send(
              "PATCH",
              "/api/v1/questions/" + questionId,
              essayPayload("Baseline v" + nextVersion, "baseline-source-v" + nextVersion, version),
              teacher);
      assertThat(updated.statusCode()).isEqualTo(200);
      assertThat(json.readTree(updated.body()).path("data").path("version").asInt())
          .isEqualTo(nextVersion);
    }
    return questionId;
  }

  private String essayPayload(String content, String sourceDocument, Integer expectedVersion) {
    String versionField = expectedVersion == null ? "" : ",\"expectedVersion\":" + expectedVersion;
    return """
        {"content":"%s","type":"ESSAY","gradingGuide":"Guide",\
        "subject":"Toán","expectedTimeSeconds":60,"cognitiveLevel":"NHAN_BIET",\
        "visibility":"PRIVATE","sourceDocument":"%s"%s,"concepts":[]}
        """
        .formatted(content, sourceDocument, versionField);
  }

  private Session loginTeacher(String email, String tenantId) throws Exception {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/login"))
            .header("Content-Type", "application/json")
            .POST(
                HttpRequest.BodyPublishers.ofString(
                    "{\"email\":\"" + email + "\",\"password\":\"long-test-password-123\"}"))
            .build();
    HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
    assertThat(response.statusCode()).isEqualTo(200);
    return new Session(
        json.readTree(response.body()).path("data").path("accessToken").asString(), tenantId);
  }

  private HttpResponse<String> send(String method, String path, String body, Session session)
      throws Exception {
    Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + session.token())
            .header("X-Tenant-Id", session.tenantId());
    if (body != null) builder.header("Content-Type", "application/json");
    if (method.equals("POST")) builder.header("Idempotency-Key", UUID.randomUUID().toString());
    builder.method(
        method,
        body == null
            ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(body));
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private record Session(String token, String tenantId) {}
}
