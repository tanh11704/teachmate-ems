package com.ems.teachmate.assessment;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import com.ems.teachmate.support.TestConcepts;
import java.net.URI;
import java.net.http.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.*;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AssessmentBlueprintApiTests {
  @Value("${local.server.port}")
  int port;

  @Autowired ObjectMapper json;
  @Autowired RecordingAccountMailer accountMail;
  @Autowired JdbcTemplate jdbc;
  private final HttpClient client = HttpClient.newHttpClient();
  private static final String POLICY =
      """
      {"durationSeconds":3600,"maxAttempts":2,"feedbackReleaseMode":"AFTER_WINDOW_CLOSE",
      "feedbackDetailLevel":"SCORE_AND_CORRECTNESS",
      "shuffleQuestions":true,"shuffleAnswers":false,"opensAt":"2026-10-17T08:00:00+07:00",
      "closesAt":"2026-10-17T10:00:00+07:00","reconnectGraceSeconds":60}
      """;

  private String assessment(Session teacher) throws Exception {
    String path = "/api/v1/assessments/" + UUID.randomUUID();
    HttpResponse<String> saved =
        request(
            "PUT",
            path,
            "{\"title\":\"Đề Toán\",\"type\":\"QUIZ\",\"expectedVersion\":0,\"policy\":"
                + POLICY
                + "}",
            teacher);
    assertThat(saved.statusCode()).as(saved.body()).isEqualTo(201);
    return path;
  }

  private UUID concept(Session teacher) {
    return TestConcepts.concept(jdbc, UUID.fromString(teacher.tenant()), "Đạo hàm", "ACTIVE");
  }

  private String question(Session teacher, UUID concept, String level, String lifecycle)
      throws Exception {
    HttpResponse<String> created =
        request(
            "POST",
            "/api/v1/questions",
            """
      {"content":"Tính %s + 1", "type":"SHORT_ANSWER","answerItems":[],"shortAnswer":"2","shortAnswerMaxLength":4,
      "subject":"Toán","expectedTimeSeconds":60,"cognitiveLevel":"%s","visibility":"PRIVATE","conceptIds":["%s"],"primaryConceptId":"%s"}
      """
                .formatted(UUID.randomUUID(), level, concept, concept),
            teacher);
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    String id = data(created).path("id").asString();
    if (lifecycle.equals("READY")) {
      HttpResponse<String> ready =
          request(
              "POST",
              "/api/v1/questions/" + id + "/lifecycle-transitions",
              "{\"targetLifecycle\":\"READY\",\"expectedVersion\":1}",
              teacher);
      assertThat(ready.statusCode()).as(ready.body()).isEqualTo(200);
    }
    return id;
  }

  private String blueprint(UUID concept, int count) {
    return """
    {"expectedBlueprintVersion":0,"pointsPerItem":1.25,"cells":[{"conceptId":"%s","cognitiveLevel":"NHAN_BIET","questionCount":%d}]}
    """
        .formatted(concept, count);
  }

  private String generation(int itemsVersion) {
    return "{\"blueprintVersion\":1,\"expectedItemsVersion\":" + itemsVersion + ",\"seed\":42}";
  }

  private void save(Session teacher, String path, UUID concept, int count) throws Exception {
    HttpResponse<String> result =
        request("PUT", path + "/blueprint", blueprint(concept, count), teacher);
    assertThat(result.statusCode()).as(result.body()).isEqualTo(200);
  }

  @Test
  void appliesAndReplaysWithSameSeedAndFingerprintAndImmutableHistory() throws Exception {
    Session teacher = register("TEACHING");
    UUID concept = concept(teacher);
    String path = assessment(teacher);
    question(teacher, concept, "NHAN_BIET", "READY");
    question(teacher, concept, "NHAN_BIET", "READY");
    save(teacher, path, concept, 2);
    UUID generation = UUID.randomUUID();
    String run = path + "/blueprint-generations/" + generation;
    HttpResponse<String> generated = request("PUT", run, generation(0), teacher);
    assertThat(generated.statusCode()).as(generated.body()).isEqualTo(201);
    assertThat(data(generated).path("status").asString()).isEqualTo("APPLIED");
    JsonNode items = data(request("GET", path + "/items", null, teacher));
    assertThat(items.path("itemCount").asInt()).isEqualTo(2);
    assertThat(items.path("totalPoints").asDouble()).isEqualTo(2.5);
    HttpResponse<String> replay = request("PUT", run, generation(0), teacher);
    assertThat(replay.statusCode()).as(replay.body()).isEqualTo(200);
    assertThat(data(replay)).isEqualTo(data(generated));
    HttpResponse<String> again =
        request(
            "PUT", path + "/blueprint-generations/" + UUID.randomUUID(), generation(1), teacher);
    assertThat(again.statusCode()).as(again.body()).isEqualTo(201);
    assertThat(data(again).path("items")).isEqualTo(data(generated).path("items"));
    assertThat(data(again).path("candidateFingerprint"))
        .isEqualTo(data(generated).path("candidateFingerprint"));
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE assessment.blueprint_generations SET seed=1 WHERE id=?", generation))
        .isInstanceOf(org.springframework.dao.DataAccessException.class);
    assertThatThrownBy(
            () ->
                jdbc.update("DELETE FROM assessment.blueprint_generations WHERE id=?", generation))
        .isInstanceOf(org.springframework.dao.DataAccessException.class);
  }

  @Test
  void incompleteLeavesManualItemsUntouchedAndPersistsMissingCells() throws Exception {
    Session teacher = register("TEACHING");
    UUID concept = concept(teacher);
    String path = assessment(teacher);
    String question = question(teacher, concept, "NHAN_BIET", "READY");
    HttpResponse<String> manual =
        request(
            "PUT",
            path + "/items",
            "{\"expectedItemsVersion\":0,\"items\":[{\"questionId\":\""
                + question
                + "\",\"questionVersion\":2,\"points\":3}]}",
            teacher);
    assertThat(manual.statusCode()).as(manual.body()).isEqualTo(200);
    save(teacher, path, concept, 2);
    UUID run = UUID.randomUUID();
    HttpResponse<String> generated =
        request("PUT", path + "/blueprint-generations/" + run, generation(1), teacher);
    assertThat(generated.statusCode()).as(generated.body()).isEqualTo(201);
    assertThat(data(generated).path("status").asString()).isEqualTo("INCOMPLETE");
    assertThat(data(generated).path("cells").get(0).path("shortfall").asInt()).isEqualTo(1);
    assertThat(data(request("GET", path + "/items", null, teacher))).isEqualTo(data(manual));
    assertThat(
            jdbc.queryForObject(
                "SELECT shortfall FROM assessment.blueprint_generations WHERE workspace_id=?::uuid AND id=?",
                Integer.class,
                teacher.tenant(),
                run))
        .isEqualTo(1);
  }

  @Test
  void excludesWrongLevelWrongConceptDraftReviewArchivedLicensedAndForeignPrivate()
      throws Exception {
    Session author = register("TEACHING"), peer = register("TEACHING");
    UUID concept = concept(author);
    String path = assessment(author);
    String eligible = question(author, concept, "NHAN_BIET", "READY");
    question(author, concept, "VAN_DUNG", "READY");
    question(author, concept(author), "NHAN_BIET", "READY");
    question(author, concept, "NHAN_BIET", "DRAFT");
    for (String lifecycle : List.of("REVIEW", "ARCHIVED")) {
      String id = question(author, concept, "NHAN_BIET", "DRAFT");
      jdbc.update("UPDATE questionbank.questions SET lifecycle=? WHERE id=?::uuid", lifecycle, id);
    }
    String licensed = question(author, concept, "NHAN_BIET", "READY");
    jdbc.update(
        "UPDATE questionbank.questions SET visibility='LICENSED' WHERE id=?::uuid", licensed);
    question(peer, concept(peer), "NHAN_BIET", "READY");
    UUID peerAccount =
        jdbc.queryForObject(
            "SELECT account_id FROM identity.memberships WHERE workspace_id=?::uuid LIMIT 1",
            UUID.class,
            peer.tenant());
    jdbc.update(
        "INSERT INTO identity.memberships(id,account_id,workspace_id,role,status) VALUES (?,?,?::uuid,'TEACHER','ACTIVE')",
        UUID.randomUUID(),
        peerAccount,
        author.tenant());
    String email =
        jdbc.queryForObject(
            "SELECT email FROM identity.accounts WHERE id=?", String.class, peerAccount);
    HttpResponse<String> login =
        request(
            "POST",
            "/api/v1/auth/login",
            json.writeValueAsString(Map.of("email", email, "password", "long-test-password-123")),
            null);
    assertThat(login.statusCode()).isEqualTo(200);
    Session inWorkspace = new Session(data(login).path("accessToken").asString(), author.tenant());
    question(inWorkspace, concept, "NHAN_BIET", "READY");
    save(author, path, concept, 2);
    HttpResponse<String> generated =
        request("PUT", path + "/blueprint-generations/" + UUID.randomUUID(), generation(0), author);
    assertThat(generated.statusCode()).as(generated.body()).isEqualTo(201);
    assertThat(data(generated).path("selectedCount").asInt()).isEqualTo(1);
    assertThat(data(generated).path("items").get(0).path("questionId").asString())
        .isEqualTo(eligible);
    // Workspace manage is shared, but another teacher's private bank remains excluded.
    HttpResponse<String> peerRun =
        request(
            "PUT",
            path + "/blueprint-generations/" + UUID.randomUUID(),
            generation(0),
            inWorkspace);
    assertThat(peerRun.statusCode()).as(peerRun.body()).isEqualTo(201);
    assertThat(data(peerRun).path("selectedCount").asInt()).isEqualTo(1);
    assertThat(data(peerRun).path("items").get(0).path("questionId").asString())
        .isNotEqualTo(eligible);
  }

  @Test
  void authorizesCurrentMembershipAndHidesForeignAssessmentConceptAndGeneration() throws Exception {
    Session teacher = register("TEACHING"),
        other = register("TEACHING"),
        student = register("LEARNING");
    String path = assessment(teacher);
    UUID concept = concept(teacher);
    save(teacher, path, concept, 1);
    assertThat(request("GET", path + "/blueprint", null, null).statusCode()).isEqualTo(401);
    assertThat(request("GET", path + "/blueprint", null, student).statusCode()).isEqualTo(403);
    assertThat(request("PUT", path + "/blueprint", blueprint(concept, 1), student).statusCode())
        .isEqualTo(403);
    assertThat(request("GET", path + "/blueprint", null, other).statusCode()).isEqualTo(404);
    assertThat(
            request(
                    "PUT",
                    path + "/blueprint-generations/" + UUID.randomUUID(),
                    generation(0),
                    other)
                .statusCode())
        .isEqualTo(404);
    String foreignPath = assessment(other);
    HttpResponse<String> foreignConcept =
        request("PUT", foreignPath + "/blueprint", blueprint(concept, 1), other);
    assertThat(foreignConcept.statusCode()).as(foreignConcept.body()).isEqualTo(422);
    JsonNode problem = json.readTree(foreignConcept.body());
    assertThat(problem.path("code").asString()).isEqualTo("ASSESSMENT_BLUEPRINT_CONCEPT_INVALID");
    assertThat(problem.path("errors").get(0).path("field").asString())
        .isEqualTo("/cells/0/conceptId");
    assertThat(problem.path("correlationId").asString()).isNotBlank();
    UUID run = UUID.randomUUID();
    assertThat(
            request("PUT", path + "/blueprint-generations/" + run, generation(0), teacher)
                .statusCode())
        .isEqualTo(201);
    UUID otherConcept = concept(other);
    save(other, foreignPath, otherConcept, 1);
    assertThat(
            request("PUT", foreignPath + "/blueprint-generations/" + run, generation(0), other)
                .statusCode())
        .isEqualTo(404);
    jdbc.update(
        "INSERT INTO identity.account_permission_overrides(account_id,workspace_id,permission_code,effect) SELECT account_id,workspace_id,'CONTENT_READ','DENY' FROM identity.memberships WHERE workspace_id=?::uuid",
        teacher.tenant());
    JsonNode read = data(request("GET", path + "/blueprint", null, teacher));
    assertThat(read.path("cells").get(0).path("availableCount").isNull()).isTrue();
    assertThat(
            request(
                    "PUT",
                    path + "/blueprint-generations/" + UUID.randomUUID(),
                    generation(0),
                    teacher)
                .statusCode())
        .isEqualTo(403);
    jdbc.update(
        "UPDATE identity.memberships SET role='REVIEWER' WHERE workspace_id=?::uuid",
        teacher.tenant());
    assertThat(request("GET", path + "/blueprint", null, teacher).statusCode()).isEqualTo(200);
    assertThat(request("PUT", path + "/blueprint", blueprint(concept, 1), teacher).statusCode())
        .isEqualTo(403);
    jdbc.update(
        "UPDATE identity.memberships SET status='SUSPENDED' WHERE workspace_id=?::uuid",
        teacher.tenant());
    assertThat(request("GET", path + "/blueprint", null, teacher).statusCode()).isEqualTo(403);
  }

  @Test
  void publishedAndStaleBlueprintAreRejectedWithoutWrites() throws Exception {
    Session teacher = register("TEACHING");
    String path = assessment(teacher);
    UUID concept = concept(teacher);
    save(teacher, path, concept, 1);
    HttpResponse<String> stale =
        request(
            "PUT",
            path + "/blueprint-generations/" + UUID.randomUUID(),
            generation(0).replace("\"blueprintVersion\":1", "\"blueprintVersion\":2"),
            teacher);
    assertThat(stale.statusCode()).isEqualTo(409);
    assertThat(json.readTree(stale.body()).path("code").asString())
        .isEqualTo("ASSESSMENT_BLUEPRINT_VERSION_CONFLICT");
    jdbc.update(
        "UPDATE assessment.assessments SET status='PUBLISHED' WHERE id=?::uuid",
        path.split("/")[4]);
    HttpResponse<String> published =
        request(
            "PUT", path + "/blueprint-generations/" + UUID.randomUUID(), generation(0), teacher);
    assertThat(published.statusCode()).isEqualTo(409);
    assertThat(json.readTree(published.body()).path("code").asString())
        .isEqualTo("ASSESSMENT_NOT_EDITABLE");
    assertThat(
            data(request("GET", path + "/blueprint", null, teacher))
                .path("latestGeneration")
                .isNull())
        .isTrue();
  }

  @Test
  void concurrentIdenticalGenerationHasOneCreatedRun() throws Exception {
    Session teacher = register("TEACHING");
    UUID concept = concept(teacher);
    String path = assessment(teacher);
    question(teacher, concept, "NHAN_BIET", "READY");
    save(teacher, path, concept, 1);
    String run = path + "/blueprint-generations/" + UUID.randomUUID();
    java.util.concurrent.CompletableFuture<HttpResponse<String>> first =
        client.sendAsync(
            build("PUT", run, generation(0), teacher), HttpResponse.BodyHandlers.ofString());
    java.util.concurrent.CompletableFuture<HttpResponse<String>> second =
        client.sendAsync(
            build("PUT", run, generation(0), teacher), HttpResponse.BodyHandlers.ofString());
    assertThat(List.of(first.join().statusCode(), second.join().statusCode()))
        .containsExactlyInAnyOrder(201, 200);
    assertThat(data(first.join())).isEqualTo(data(second.join()));
    assertThat(data(request("GET", path + "/items", null, teacher)).path("itemsVersion").asInt())
        .isEqualTo(1);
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
            "blueprint-" + UUID.randomUUID() + "@example.test",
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
