package com.ems.teachmate.assessment;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.assessment.application.port.in.ConfigureAssessmentPolicy;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackDetailLevel;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackReleaseMode;
import com.ems.teachmate.assessment.domain.model.AssessmentType;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.net.URI;
import java.net.http.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.*;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AssessmentPolicyApiTests {
  @Value("${local.server.port}")
  int port;

  @Autowired RecordingAccountMailer accountMail;

  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate jdbc;
  @Autowired TransactionTemplate transactions;
  @Autowired ConfigureAssessmentPolicy configuration;
  private final HttpClient client = HttpClient.newHttpClient();
  private static final String POLICY =
      """
      {"durationSeconds":3600,"maxAttempts":2,"feedbackReleaseMode":"AFTER_WINDOW_CLOSE",
      "feedbackDetailLevel":"SCORE_AND_CORRECTNESS",
      "shuffleQuestions":true,"shuffleAnswers":false,"opensAt":"2026-10-17T08:00:00+07:00",
      "closesAt":"2026-10-17T10:00:00+07:00","reconnectGraceSeconds":60}
      """;

  @Test
  void configureReplayHistoryValidationAndPreview() throws Exception {
    Session teacher = register("TEACHING");
    String id = UUID.randomUUID().toString();
    String path = "/api/v1/assessments/" + id;
    HttpResponse<String> created = request("PUT", path, body(0, POLICY), teacher);
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    assertThat(data(created).path("warnings").get(0).asString()).isEqualTo("WINDOW_ALREADY_CLOSED");
    assertThat(data(created).path("policySnapshot").path("version").asInt()).isEqualTo(1);
    assertThat(data(created).path("policySnapshot").path("policy").path("opensAt").asString())
        .isEqualTo("2026-10-17T01:00:00Z");
    assertThat(request("PUT", path, body(0, POLICY), teacher).statusCode()).isEqualTo(200);
    assertThat(count(id)).isEqualTo(1);
    String revised = POLICY.replace("3600", "1800");
    HttpResponse<String> updated = request("PUT", path, body(1, revised), teacher);
    assertThat(updated.statusCode()).as(updated.body()).isEqualTo(200);
    assertThat(data(updated).path("policySnapshot").path("version").asInt()).isEqualTo(2);
    assertThat(count(id)).isEqualTo(2);
    HttpResponse<String> old = request("GET", path + "/policy-versions/1", null, teacher);
    assertThat(old.statusCode()).isEqualTo(200);
    assertThat(data(old).path("policy").path("durationSeconds").asInt()).isEqualTo(3600);
    assertThat(request("PUT", path, body(0, revised), teacher).statusCode()).isEqualTo(409);
    HttpResponse<String> invalid =
        request("PUT", path, body(2, POLICY.replace("10:00:00", "07:00:00")), teacher);
    assertThat(invalid.statusCode()).isEqualTo(422);
    assertThat(invalid.headers().firstValue("content-type").orElse(""))
        .contains("application/problem+json");
    assertThat(json.readTree(invalid.body()).path("errors").get(0).path("field").asString())
        .isEqualTo("/policy/closesAt");
    assertThat(json.readTree(invalid.body()).path("errors").get(0).path("message").asString())
        .isEqualTo("Giờ kết thúc phải sau giờ bắt đầu.");
    assertThat(json.readTree(invalid.body()).path("correlationId").asString()).isNotBlank();
    assertThat(
            request("PUT", path, body(2, POLICY.replace("\"maxAttempts\":2,", "")), teacher)
                .statusCode())
        .isEqualTo(422);
    String future =
        POLICY.replace("2026-10-17T08", "2099-10-17T08").replace("2026-10-17T10", "2099-10-17T10");
    HttpResponse<String> preview =
        request("POST", "/api/v1/assessments/policy-previews", future, teacher);
    assertThat(preview.statusCode()).as(preview.body()).isEqualTo(200);
    assertThat(data(preview).path("availabilityStatus").asString()).isEqualTo("NOT_OPEN_YET");
    assertThat(data(preview).path("canStartNow").asBoolean()).isFalse();
    assertThat(data(preview).path("hypotheticalDeadlineAt").asString())
        .isEqualTo("2099-10-17T02:00:00Z");
    HttpResponse<String> invalidPreview =
        request(
            "POST",
            "/api/v1/assessments/policy-previews",
            POLICY.replace("10:00:00", "07:00:00"),
            teacher);
    assertThat(invalidPreview.statusCode()).isEqualTo(422);
    assertThat(json.readTree(invalidPreview.body()).path("errors").get(0).path("field").asString())
        .isEqualTo("/closesAt");
    assertThat(count(id)).isEqualTo(2);
    assertThat(request("GET", path + "/policy-versions/0", null, teacher).statusCode())
        .isEqualTo(422);
    assertThat(
            request("PUT", path, body(2, POLICY.replace("AFTER_WINDOW_CLOSE", "UNKNOWN")), teacher)
                .statusCode())
        .isEqualTo(400);
    assertThat(request("PUT", path, "{", teacher).statusCode()).isEqualTo(400);
    assertThat(data(request("GET", "/api/v1/assessments", null, teacher)).path("items").toString())
        .contains(id);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE assessment.policy_snapshots SET max_attempts=3 WHERE assessment_id=?::uuid",
                    id))
        .isInstanceOf(org.springframework.dao.DataAccessException.class);
  }

  @Test
  void typesOwnerAndDraftStatusPersistAndTypeChangesKeepPolicy() throws Exception {
    Session teacher = register("TEACHING");
    for (AssessmentType type : AssessmentType.values()) {
      String id = UUID.randomUUID().toString();
      String path = "/api/v1/assessments/" + id;
      String payload = body(0, POLICY).replace("QUIZ", type.name());
      HttpResponse<String> created = request("PUT", path, payload, teacher);
      assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
      JsonNode stored = data(request("GET", path, null, teacher));
      assertThat(stored.path("type").asString()).isEqualTo(type.name());
      assertThat(stored.path("status").asString()).isEqualTo("DRAFT");
      assertThat(stored.path("ownerId").asString()).isEqualTo(accountOf(teacher).toString());
      assertThat(stored.path("workspaceId").asString()).isEqualTo(teacher.tenant());
      assertThat(stored.path("policySnapshot").path("version").asInt()).isEqualTo(1);
      assertThat(request("PUT", path, payload, teacher).statusCode()).isEqualTo(200);
      String changed = body(1, POLICY).replace("QUIZ", "DRILL");
      assertThat(request("PUT", path, changed, teacher).statusCode()).isEqualTo(200);
      JsonNode revised = data(request("GET", path, null, teacher));
      assertThat(revised.path("type").asString()).isEqualTo("DRILL");
      assertThat(revised.path("ownerId")).isEqualTo(stored.path("ownerId"));
      assertThat(revised.path("policySnapshot").path("policy"))
          .isEqualTo(stored.path("policySnapshot").path("policy"));
      assertThat(revised.path("policySnapshot").path("version").asInt()).isEqualTo(2);
      assertThat(count(id)).isEqualTo(2);
    }
  }

  @Test
  void publishedAssessmentRejectsEvenAnIdenticalRetry() throws Exception {
    Session teacher = register("TEACHING");
    String id = UUID.randomUUID().toString();
    String path = "/api/v1/assessments/" + id;
    assertThat(request("PUT", path, body(0, POLICY), teacher).statusCode()).isEqualTo(201);
    jdbc.update(
        "UPDATE assessment.assessments SET status='PUBLISHED' WHERE workspace_id=?::uuid AND id=?::uuid",
        teacher.tenant(),
        id);
    assertThat(data(request("GET", path, null, teacher)).path("status").asString())
        .isEqualTo("PUBLISHED");
    for (int version : new int[] {0, 1}) {
      HttpResponse<String> rejected = request("PUT", path, body(version, POLICY), teacher);
      assertThat(rejected.statusCode()).as(rejected.body()).isEqualTo(409);
      assertThat(json.readTree(rejected.body()).path("code").asString())
          .isEqualTo("ASSESSMENT_NOT_EDITABLE");
    }
    assertThat(count(id)).isEqualTo(1);
  }

  @Test
  void requiresKnownTypeAndPersistsUnlimitedHomeworkWithoutChangingHistory() throws Exception {
    Session teacher = register("TEACHING");
    String id = UUID.randomUUID().toString();
    String path = "/api/v1/assessments/" + id;
    HttpResponse<String> missing =
        request("PUT", path, body(0, POLICY).replace("\"type\":\"QUIZ\",", ""), teacher);
    assertThat(missing.statusCode()).isEqualTo(422);
    assertThat(json.readTree(missing.body()).path("errors").get(0).path("field").asString())
        .isEqualTo("/type");
    assertThat(
            request("PUT", path, body(0, POLICY).replace("QUIZ", "UNKNOWN"), teacher).statusCode())
        .isEqualTo(400);
    String homework = body(0, POLICY.replace("3600", "0")).replace("QUIZ", "HOMEWORK");
    assertThat(request("PUT", path, homework, teacher).statusCode()).isEqualTo(201);
    JsonNode stored = data(request("GET", path, null, teacher));
    assertThat(stored.path("policySnapshot").path("policy").path("durationSeconds").asInt())
        .isZero();
    assertThat(
            request("PUT", path, body(1, POLICY).replace("QUIZ", "HOMEWORK"), teacher).statusCode())
        .isEqualTo(200);
    JsonNode history = data(request("GET", path + "/policy-versions/1", null, teacher));
    assertThat(history.path("policy").path("durationSeconds").asInt()).isZero();
    assertThat(request("PUT", path, body(2, POLICY.replace("3600", "-1")), teacher).statusCode())
        .isEqualTo(422);
  }

  @Test
  void tenantRoleAndRevocationBoundaries() throws Exception {
    Session a = register("TEACHING");
    Session b = register("TEACHING");
    String path = "/api/v1/assessments/" + UUID.randomUUID();
    assertThat(request("PUT", path, body(0, POLICY), a).statusCode()).isEqualTo(201);
    assertThat(request("GET", path, null, new Session(a.token(), null)).statusCode())
        .isEqualTo(400);
    assertThat(request("GET", path, null, new Session(a.token(), b.tenant())).statusCode())
        .isEqualTo(403);
    assertThat(request("GET", path, null, b).statusCode()).isEqualTo(404);
    assertThat(request("GET", path + "/policy-versions/1", null, b).statusCode()).isEqualTo(404);
    assertThat(request("PUT", path, body(1, POLICY), b).statusCode()).isEqualTo(404);
    assertThat(request("PUT", path, body(0, POLICY), b).statusCode()).isEqualTo(404);
    assertThat(request("GET", path, null, a).statusCode()).isEqualTo(200);
    Session student = register("LEARNING");
    assertThat(request("GET", "/api/v1/assessments", null, student).statusCode()).isEqualTo(403);
    assertThat(
            request("PUT", "/api/v1/assessments/" + UUID.randomUUID(), body(0, POLICY), student)
                .statusCode())
        .isEqualTo(403);
    jdbc.update(
        "INSERT INTO identity.account_permission_overrides(account_id,workspace_id,permission_code,effect) SELECT account_id,workspace_id,'ASSESSMENT_MANAGE','DENY' FROM identity.memberships WHERE workspace_id=?::uuid",
        a.tenant());
    assertThat(request("PUT", path, body(1, POLICY), a).statusCode()).isEqualTo(403);
    jdbc.update("DELETE FROM identity.memberships WHERE workspace_id=?::uuid", a.tenant());
    assertThat(request("GET", path, null, a).statusCode()).isEqualTo(403);
  }

  @Test
  void reviewerReadsThroughDatabasePermissionsButCannotManage() throws Exception {
    Session teacher = register("TEACHING");
    String path = "/api/v1/assessments/" + UUID.randomUUID();
    assertThat(request("PUT", path, body(0, POLICY), teacher).statusCode()).isEqualTo(201);
    String account =
        jdbc.queryForObject(
            "SELECT account_id::text FROM identity.memberships WHERE workspace_id=?::uuid LIMIT 1",
            String.class,
            teacher.tenant());
    jdbc.update("DELETE FROM identity.memberships WHERE workspace_id=?::uuid", teacher.tenant());
    jdbc.update(
        "INSERT INTO identity.memberships(id,account_id,workspace_id,role,status) VALUES (?::uuid,?::uuid,?::uuid,'REVIEWER','ACTIVE')",
        UUID.randomUUID().toString(),
        account,
        teacher.tenant());
    assertThat(request("GET", path, null, teacher).statusCode()).isEqualTo(200);
    assertThat(request("PUT", path, body(1, POLICY.replace("3600", "1800")), teacher).statusCode())
        .isEqualTo(403);
  }

  // Exercise different speculative-insert interleavings across both unique indexes.
  @RepeatedTest(10)
  void concurrentCreatesOfOneIdReplayOrConflictWithoutAborting() throws Exception {
    Session teacher = register("TEACHING");
    String same = "/api/v1/assessments/" + UUID.randomUUID();
    List<Integer> replay = sendTogether(same, body(0, POLICY), body(0, POLICY), teacher);
    assertThat(replay).containsExactlyInAnyOrder(201, 200);
    String different = "/api/v1/assessments/" + UUID.randomUUID();
    List<Integer> conflict =
        sendTogether(different, body(0, POLICY), body(0, POLICY.replace("3600", "900")), teacher);
    assertThat(conflict).containsExactlyInAnyOrder(201, 409);
    String differentType = "/api/v1/assessments/" + UUID.randomUUID();
    assertThat(
            sendTogether(
                differentType, body(0, POLICY), body(0, POLICY).replace("QUIZ", "MOCK"), teacher))
        .containsExactlyInAnyOrder(201, 409);
    for (String path : List.of(same, different, differentType))
      assertThat(count(path.substring(path.lastIndexOf('/') + 1))).isEqualTo(1);
  }

  @Test
  void requestBlockedBehindUncommittedCreateReplaysOrConflictsAfterCommit() throws Exception {
    Session teacher = register("TEACHING");
    assertThat(raceAgainstOpenCreate(teacher, POLICY)).isEqualTo(200);
    assertThat(raceAgainstOpenCreate(teacher, POLICY.replace("3600", "900"))).isEqualTo(409);
  }

  // Holds the creating transaction open after its INSERT so the HTTP request must wait on the
  // primary key, then commits; the waiting request has to take the lost-race branch.
  private int raceAgainstOpenCreate(Session teacher, String competingPolicy) throws Exception {
    UUID id = UUID.randomUUID();
    TenantContext tenant =
        new TenantContext(UUID.fromString(teacher.tenant()), accountOf(teacher), "race-test");
    CountDownLatch inserted = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    ExecutorService holder = Executors.newSingleThreadExecutor();
    try {
      Future<?> creating =
          holder.submit(
              () ->
                  transactions.executeWithoutResult(
                      status -> {
                        configuration.configure(
                            tenant, id, "Đề Toán", AssessmentType.QUIZ, 0, domainPolicy());
                        inserted.countDown();
                        await(release);
                      }));
      assertThat(inserted.await(10, TimeUnit.SECONDS)).isTrue();
      CompletableFuture<HttpResponse<String>> competing =
          client.sendAsync(
              build("PUT", "/api/v1/assessments/" + id, body(0, competingPolicy), teacher),
              HttpResponse.BodyHandlers.ofString());
      assertThatThrownBy(() -> competing.get(1, TimeUnit.SECONDS))
          .as("the competing request must wait for the open transaction")
          .isInstanceOf(TimeoutException.class);
      release.countDown();
      creating.get(10, TimeUnit.SECONDS);
      HttpResponse<String> response = competing.get(10, TimeUnit.SECONDS);
      assertThat(count(id.toString())).isEqualTo(1);
      return response.statusCode();
    } finally {
      release.countDown();
      holder.shutdownNow();
    }
  }

  @Test
  void listsAssessmentsWithCursorPagination() throws Exception {
    Session teacher = register("TEACHING");
    for (String title : List.of("Đề A", "Đề B", "Đề C"))
      assertThat(
              request(
                      "PUT",
                      "/api/v1/assessments/" + UUID.randomUUID(),
                      body(0, POLICY).replace("Đề Toán", title),
                      teacher)
                  .statusCode())
          .isEqualTo(201);
    JsonNode first = data(request("GET", "/api/v1/assessments?limit=2", null, teacher));
    assertThat(first.path("items").size()).isEqualTo(2);
    assertThat(first.path("items").get(0).path("title").asString()).isEqualTo("Đề A");
    assertThat(first.path("hasMore").asBoolean()).isTrue();
    JsonNode second =
        data(
            request(
                "GET",
                "/api/v1/assessments?limit=2&cursor=" + first.path("nextCursor").asString(),
                null,
                teacher));
    assertThat(second.path("items").size()).isEqualTo(1);
    assertThat(second.path("items").get(0).path("title").asString()).isEqualTo("Đề C");
    assertThat(second.path("hasMore").asBoolean()).isFalse();
    assertThat(second.path("nextCursor").isNull()).isTrue();
    HttpResponse<String> badCursor =
        request("GET", "/api/v1/assessments?cursor=not-a-cursor", null, teacher);
    assertThat(badCursor.statusCode()).isEqualTo(422);
    assertThat(json.readTree(badCursor.body()).path("errors").get(0).path("field").asString())
        .isEqualTo("/cursor");
    HttpResponse<String> badLimit = request("GET", "/api/v1/assessments?limit=0", null, teacher);
    assertThat(badLimit.statusCode()).isEqualTo(422);
    assertThat(json.readTree(badLimit.body()).path("errors").get(0).path("field").asString())
        .isEqualTo("/limit");
  }

  private UUID accountOf(Session session) {
    return jdbc.queryForObject(
        "SELECT account_id FROM identity.memberships WHERE workspace_id=?::uuid LIMIT 1",
        UUID.class,
        session.tenant());
  }

  private static AssessmentPolicy domainPolicy() {
    return new AssessmentPolicy(
        3600,
        2,
        FeedbackReleaseMode.AFTER_WINDOW_CLOSE,
        FeedbackDetailLevel.SCORE_AND_CORRECTNESS,
        true,
        false,
        Instant.parse("2026-10-17T01:00:00Z"),
        Instant.parse("2026-10-17T03:00:00Z"),
        60,
        com.ems.teachmate.assessment.domain.model.RepetitionPolicy.allowRepeat());
  }

  private static void await(CountDownLatch latch) {
    try {
      if (!latch.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("latch timeout");
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(exception);
    }
  }

  private List<Integer> sendTogether(String path, String first, String second, Session session) {
    CompletableFuture<HttpResponse<String>> a =
        client.sendAsync(build("PUT", path, first, session), HttpResponse.BodyHandlers.ofString());
    CompletableFuture<HttpResponse<String>> b =
        client.sendAsync(build("PUT", path, second, session), HttpResponse.BodyHandlers.ofString());
    List<HttpResponse<String>> responses = List.of(a.join(), b.join());
    assertThat(responses)
        .allSatisfy(
            response -> assertThat(response.statusCode()).as(response.body()).isNotEqualTo(500));
    return responses.stream().map(HttpResponse::statusCode).toList();
  }

  @Test
  void concurrentEditsCreateOnlyOneNewVersion() throws Exception {
    Session teacher = register("TEACHING");
    String id = UUID.randomUUID().toString();
    String path = "/api/v1/assessments/" + id;
    assertThat(request("PUT", path, body(0, POLICY), teacher).statusCode()).isEqualTo(201);
    CompletableFuture<HttpResponse<String>> a =
        client.sendAsync(
            build("PUT", path, body(1, POLICY.replace("3600", "1800")), teacher),
            HttpResponse.BodyHandlers.ofString());
    CompletableFuture<HttpResponse<String>> b =
        client.sendAsync(
            build("PUT", path, body(1, POLICY.replace("3600", "900")), teacher),
            HttpResponse.BodyHandlers.ofString());
    assertThat(List.of(a.get().statusCode(), b.get().statusCode()))
        .containsExactlyInAnyOrder(200, 409);
    assertThat(count(id)).isEqualTo(2);
  }

  private int count(String id) {
    return jdbc.queryForObject(
        "SELECT COUNT(*) FROM assessment.policy_snapshots WHERE assessment_id=?::uuid",
        Integer.class,
        id);
  }

  private String body(int version, String policy) {
    return "{\"title\":\"Đề Toán\",\"type\":\"QUIZ\",\"expectedVersion\":"
        + version
        + ",\"policy\":"
        + policy
        + "}";
  }

  private JsonNode data(HttpResponse<String> response) {
    return json.readTree(response.body()).path("data");
  }

  private Session register(String intent) throws Exception {
    HttpResponse<String> response =
        TestAccounts.registerVerified(
            client,
            port,
            accountMail,
            "policy-" + UUID.randomUUID() + "@example.test",
            "long-test-password-123",
            intent);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    JsonNode session = data(response);
    return new Session(
        session.path("accessToken").asString(),
        session.path("user").path("memberships").get(0).path("workspaceId").asString());
  }

  private HttpResponse<String> request(String method, String path, String body, Session session)
      throws Exception {
    return client.send(build(method, path, body, session), HttpResponse.BodyHandlers.ofString());
  }

  private HttpRequest build(String method, String path, String body, Session session) {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body));
    if (session != null) {
      builder.header("Authorization", "Bearer " + session.token());
      if (session.tenant() != null) builder.header("X-Tenant-Id", session.tenant());
    }
    return builder.build();
  }

  private record Session(String token, String tenant) {}
}
