package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.*;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;

/** Real HTTP/security/database regression for TM-180 across all three required contexts. */
class RestCreateIdempotencyTests extends CurriculumApiTestSupport {
  private final HttpClient http = HttpClient.newHttpClient();
  private static final String CLASSROOM = "{\"name\":\"Lớp thử\",\"subject\":\"Toán\"}";
  private static final String QUESTION =
      """
      {"content":"Câu hỏi thử","type":"SHORT_ANSWER","shortAnswer":"12","shortAnswerMaxLength":4,"subject":"Toán","expectedTimeSeconds":45,"cognitiveLevel":"VAN_DUNG"}
      """;

  HttpResponse<String> post(Account actor, UUID tenant, String path, String key, String body)
      throws Exception {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + actor.accessToken())
            .header("X-Tenant-Id", tenant.toString())
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body));
    if (key != null) builder.header("Idempotency-Key", key);
    return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  @Test
  void replaysAndRejectsChangedBodiesInAllRequiredContexts() throws Exception {
    Account teacher = register("TEACHING");
    List<String> paths = List.of("/api/v1/classrooms", "/api/v1/questions", API + "/subjects");
    List<String> bodies =
        List.of(CLASSROOM, QUESTION, "{\"name\":\"Toán thử\",\"gradeLevel\":\"Lớp 10\"}");
    List<String> tables =
        List.of("classroom.classrooms", "questionbank.questions", "curriculum.subjects");
    for (int i = 0; i < paths.size(); i++) {
      String key = UUID.randomUUID().toString();
      HttpResponse<String> first =
          post(teacher, teacher.workspaceId(), paths.get(i), key, bodies.get(i));
      assertThat(first.statusCode()).as(first.body()).isEqualTo(201);
      HttpResponse<String> retry =
          post(teacher, teacher.workspaceId(), paths.get(i), key, bodies.get(i));
      assertThat(retry.statusCode()).isEqualTo(201);
      assertThat(json.readTree(retry.body())).isEqualTo(json.readTree(first.body()));
      assertProblem(
          post(
              teacher,
              teacher.workspaceId(),
              paths.get(i),
              key,
              bodies.get(i).replace("thử", "khác")),
          409,
          "IDEMPOTENCY_KEY_REUSED");
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM " + tables.get(i) + " WHERE id=?",
                  Long.class,
                  UUID.fromString(data(first).path("id").asString())))
          .isEqualTo(1L);
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM " + tables.get(i) + " WHERE workspace_id=?",
                  Long.class,
                  teacher.workspaceId()))
          .isEqualTo(1L);
    }
  }

  @Test
  void concurrentRetriesProduceOneResourceAndExpiryAllowsAnother() throws Exception {
    Account teacher = register("TEACHING");
    String key = UUID.randomUUID().toString();
    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      CountDownLatch start = new CountDownLatch(1);
      Callable<HttpResponse<String>> action =
          () -> {
            start.await();
            return post(teacher, teacher.workspaceId(), "/api/v1/classrooms", key, CLASSROOM);
          };
      Future<HttpResponse<String>> a = executor.submit(action);
      Future<HttpResponse<String>> b = executor.submit(action);
      start.countDown();
      HttpResponse<String> first = a.get(30, TimeUnit.SECONDS);
      HttpResponse<String> second = b.get(30, TimeUnit.SECONDS);
      assertThat(first.statusCode()).as(first.body()).isEqualTo(201);
      assertThat(second.statusCode()).as(second.body()).isEqualTo(201);
      assertThat(json.readTree(first.body())).isEqualTo(json.readTree(second.body()));
      jdbc.update(
          "UPDATE platform.create_receipts SET expires_at=now()-interval '1 second' WHERE tenant_id=?",
          teacher.workspaceId());
      HttpResponse<String> expired =
          post(
              teacher,
              teacher.workspaceId(),
              "/api/v1/classrooms",
              key,
              CLASSROOM.replace("thử", "mới"));
      assertThat(expired.statusCode()).as(expired.body()).isEqualTo(201);
      assertThat(data(expired).path("id").asString())
          .isNotEqualTo(data(first).path("id").asString());
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM classroom.classrooms WHERE workspace_id=?",
                  Long.class,
                  teacher.workspaceId()))
          .isEqualTo(2L);
    }
  }

  @Test
  void replayDoesNotBypassTenantOrSuspendedMembershipAndHeadersAreRequired() throws Exception {
    Account teacher = register("TEACHING");
    Account other = register("TEACHING");
    String key = UUID.randomUUID().toString();
    assertThat(
            post(teacher, teacher.workspaceId(), "/api/v1/classrooms", null, CLASSROOM)
                .statusCode())
        .isEqualTo(400);
    assertThat(
            post(teacher, teacher.workspaceId(), "/api/v1/classrooms", " ", CLASSROOM).statusCode())
        .isEqualTo(400);
    assertThat(
            post(teacher, teacher.workspaceId(), "/api/v1/classrooms", key, CLASSROOM).statusCode())
        .isEqualTo(201);
    assertThat(
            post(other, teacher.workspaceId(), "/api/v1/classrooms", key, CLASSROOM).statusCode())
        .isEqualTo(403);
    assertThat(post(other, other.workspaceId(), "/api/v1/classrooms", key, CLASSROOM).statusCode())
        .isEqualTo(201);
    jdbc.update(
        "UPDATE identity.memberships SET status='SUSPENDED' WHERE account_id=? AND workspace_id=?",
        teacher.accountId(),
        teacher.workspaceId());
    assertThat(
            post(teacher, teacher.workspaceId(), "/api/v1/classrooms", key, CLASSROOM).statusCode())
        .isEqualTo(403);
  }

  @Test
  void businessFailureDoesNotConsumeKey() throws Exception {
    Account teacher = register("TEACHING");
    String key = UUID.randomUUID().toString();
    HttpResponse<String> invalid =
        post(teacher, teacher.workspaceId(), API + "/subjects", key, "{\"name\":\"\"}");
    assertThat(invalid.statusCode()).isEqualTo(422);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM platform.create_receipts WHERE tenant_id=?",
                Long.class,
                teacher.workspaceId()))
        .isZero();
    assertThat(
            post(
                    teacher,
                    teacher.workspaceId(),
                    API + "/subjects",
                    key,
                    "{\"name\":\"Toán\",\"gradeLevel\":\"Lớp 10\"}")
                .statusCode())
        .isEqualTo(201);
  }

  @Test
  void receiptWriteFailureRollsBackResourceAndOutbox() throws Exception {
    Account teacher = register("TEACHING");
    String key = UUID.randomUUID().toString();
    String constraint = "tm180_receipt_fault_" + UUID.randomUUID().toString().replace("-", "");
    jdbc.execute(
        "ALTER TABLE platform.create_receipts ADD CONSTRAINT "
            + constraint
            + " CHECK (actor_id <> '"
            + teacher.accountId()
            + "'::uuid)");
    try {
      assertThat(
              post(teacher, teacher.workspaceId(), "/api/v1/classrooms", key, CLASSROOM)
                  .statusCode())
          .isEqualTo(500);
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM classroom.classrooms WHERE workspace_id=?",
                  Long.class,
                  teacher.workspaceId()))
          .isZero();
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM platform.create_receipts WHERE tenant_id=?",
                  Long.class,
                  teacher.workspaceId()))
          .isZero();
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM platform.domain_event_outbox WHERE tenant_id=? AND event_type='classroom.created'",
                  Long.class,
                  teacher.workspaceId()))
          .isZero();
    } finally {
      jdbc.execute("ALTER TABLE platform.create_receipts DROP CONSTRAINT " + constraint);
    }
    assertThat(
            post(teacher, teacher.workspaceId(), "/api/v1/classrooms", key, CLASSROOM).statusCode())
        .isEqualTo(201);
  }
}
