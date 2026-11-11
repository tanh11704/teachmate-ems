package com.ems.teachmate.assessment;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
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
class AssessmentItemsApiTests {
  @Value("${local.server.port}")
  int port;

  @Autowired ObjectMapper json;
  @Autowired RecordingAccountMailer accountMail;
  private final Map<String, Integer> questionVersions = new HashMap<>();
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
    assertThat(
            request(
                    "PUT",
                    path,
                    "{\"title\":\"Đề Toán\",\"type\":\"QUIZ\",\"expectedVersion\":0,\"policy\":"
                        + POLICY
                        + "}",
                    teacher)
                .statusCode())
        .isEqualTo(201);
    return path + "/items";
  }

  private String question(Session teacher, String lifecycle) throws Exception {
    HttpResponse<String> response =
        request(
            "POST",
            "/api/v1/questions",
            """
 {"content":"Tính 1+1", "type":"SHORT_ANSWER", "answerItems":[], "shortAnswer":"2", "shortAnswerMaxLength":4,
 "subject":"Toán", "expectedTimeSeconds":60, "cognitiveLevel":"NHAN_BIET",  "visibility":"PRIVATE", "concepts":["addition"]}
 """,
            teacher);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    String id = data(response).path("id").asString();
    if (lifecycle.equals("READY")) {
      HttpResponse<String> transitioned =
          request(
              "POST",
              "/api/v1/questions/" + id + "/lifecycle-transitions",
              "{\"targetLifecycle\":\"READY\",\"expectedVersion\":1}",
              teacher);
      assertThat(transitioned.statusCode()).as(transitioned.body()).isEqualTo(200);
      questionVersions.put(id, 2);
    }
    return id;
  }

  private String item(String id, String points) {
    return "{\"questionId\":\""
        + id
        + "\",\"questionVersion\":"
        + questionVersions.getOrDefault(id, 1)
        + ",\"points\":"
        + points
        + "}";
  }

  private String body(int version, String... items) {
    return "{\"expectedItemsVersion\":" + version + ",\"items\":[" + String.join(",", items) + "]}";
  }

  private void problem(HttpResponse<String> response, String code, String field) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(422);
    JsonNode result = json.readTree(response.body());
    assertThat(result.path("code").asString()).isEqualTo(code);
    assertThat(result.path("errors").get(0).path("field").asString()).isEqualTo(field);
    assertThat(result.path("errors").get(0).path("code").asString()).isEqualTo(code);
    assertThat(result.path("correlationId").asString()).isNotBlank();
    assertThat(response.headers().firstValue("content-type").orElse(""))
        .contains("application/problem+json");
  }

  @Test
  void savesReordersRemovesReplaysAndConflicts() throws Exception {
    Session teacher = register("TEACHING");
    String path = assessment(teacher);
    String a = question(teacher, "READY"), b = question(teacher, "READY");
    HttpResponse<String> saved =
        request("PUT", path, body(0, item(a, "1.25"), item(b, "2")), teacher);
    assertThat(saved.statusCode()).as(saved.body()).isEqualTo(200);
    assertThat(data(saved).path("itemCount").asInt()).isEqualTo(2);
    assertThat(data(saved).path("totalPoints").asDouble()).isEqualTo(3.25);
    assertThat(data(saved).path("totalExpectedTimeSeconds").asInt()).isEqualTo(120);
    assertThat(saved.body()).doesNotContain("\"correct\"", "\"shortAnswer\"", "\"gradingGuide\"");
    assertThat(data(request("GET", path, null, teacher))).isEqualTo(data(saved));
    HttpResponse<String> reordered =
        request("PUT", path, body(1, item(b, "2"), item(a, "1.25")), teacher);
    assertThat(reordered.statusCode()).as(reordered.body()).isEqualTo(200);
    assertThat(data(reordered).path("items").get(0).path("questionId").asString()).isEqualTo(b);
    assertThat(data(reordered).path("items").get(0).path("position").asInt()).isEqualTo(1);
    HttpResponse<String> removed = request("PUT", path, body(2, item(a, "1.25")), teacher);
    assertThat(removed.statusCode()).as(removed.body()).isEqualTo(200);
    assertThat(data(removed).path("itemCount").asInt()).isEqualTo(1);
    assertThat(data(removed).path("totalPoints").asDouble()).isEqualTo(1.25);
    assertThat(
            data(request("PUT", path, body(2, item(a, "1.25")), teacher))
                .path("itemsVersion")
                .asInt())
        .isEqualTo(3);
    HttpResponse<String> stale = request("PUT", path, body(1, item(b, "1")), teacher);
    assertThat(stale.statusCode()).isEqualTo(409);
    assertThat(json.readTree(stale.body()).path("code").asString())
        .isEqualTo("ASSESSMENT_ITEMS_VERSION_CONFLICT");
  }

  @Test
  void previewKeepsCapturedConceptNameAfterCurriculumRename() throws Exception {
    Session teacher = register("TEACHING");
    UUID workspace = UUID.fromString(teacher.tenant());
    UUID author =
        jdbc.queryForObject(
            "SELECT account_id FROM identity.memberships WHERE workspace_id = ? LIMIT 1",
            UUID.class,
            workspace);
    UUID subject = UUID.randomUUID();
    UUID chapter = UUID.randomUUID();
    UUID lesson = UUID.randomUUID();
    UUID concept = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO curriculum.subjects(id, workspace_id, name, grade_level, status, created_by) VALUES (?, ?, 'Math', '12', 'ACTIVE', ?)",
        subject,
        workspace,
        author);
    jdbc.update(
        """
        INSERT INTO curriculum.topics(id, workspace_id, subject_id, parent_id, kind, name, sort_order, created_by)
        VALUES (?, ?, ?, NULL, 'CHAPTER', 'Chapter', 0, ?), (?, ?, ?, ?, 'LESSON', 'Lesson', 0, ?)
        """,
        chapter,
        workspace,
        subject,
        author,
        lesson,
        workspace,
        subject,
        chapter,
        author);
    jdbc.update(
        "INSERT INTO curriculum.concepts(id, workspace_id, subject_id, topic_id, name, sort_order, status, created_by) VALUES (?, ?, ?, ?, 'Captured addition', 0, 'ACTIVE', ?)",
        concept,
        workspace,
        subject,
        lesson,
        author);
    HttpResponse<String> created =
        request(
            "POST",
            "/api/v1/questions",
            """
        {"content":"Calculate 1+1","type":"SHORT_ANSWER","answerItems":[],"shortAnswer":"2",\
        "shortAnswerMaxLength":4,"subject":"Math","expectedTimeSeconds":60,\
        "cognitiveLevel":"NHAN_BIET","visibility":"PRIVATE","conceptIds":["%s"],"primaryConceptId":"%s"}
        """
                .formatted(concept, concept),
            teacher);
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    assertThat(data(created).path("concepts")).isEmpty();
    String id = data(created).path("id").asString();
    HttpResponse<String> ready =
        request(
            "POST",
            "/api/v1/questions/" + id + "/lifecycle-transitions",
            "{\"targetLifecycle\":\"READY\",\"expectedVersion\":1}",
            teacher);
    assertThat(ready.statusCode()).as(ready.body()).isEqualTo(200);
    questionVersions.put(id, 2);
    String path = assessment(teacher);
    HttpResponse<String> saved = request("PUT", path, body(0, item(id, "1")), teacher);
    assertThat(saved.statusCode()).as(saved.body()).isEqualTo(200);
    assertThat(
            jdbc.update(
                "UPDATE curriculum.concepts SET name = 'Renamed addition' WHERE id = ?", concept))
        .isEqualTo(1);
    HttpResponse<String> preview = request("GET", path, null, teacher);
    assertThat(preview.statusCode()).as(preview.body()).isEqualTo(200);
    JsonNode selected = data(preview).path("items").get(0);
    assertThat(selected.path("questionId").asString()).isEqualTo(id);
    assertThat(selected.path("questionVersion").asInt()).isEqualTo(2);
    assertThat(selected.path("question").path("concepts").valueStream().map(JsonNode::asString))
        .containsExactly("Captured addition");
    assertThat(preview.body()).doesNotContain("Renamed addition");
  }

  @Test
  void rejectsInvalidQuestionsDuplicateAndTenantCrossing() throws Exception {
    Session teacher = register("TEACHING"), other = register("TEACHING");
    String path = assessment(teacher),
        ready = question(teacher, "READY"),
        draft = question(teacher, "DRAFT");
    problem(
        request("PUT", path, body(0, item(ready, "1"), item(ready, "2")), teacher),
        "ASSESSMENT_ITEM_DUPLICATE",
        "/items/1/questionId");
    problem(
        request("PUT", path, body(0, item(draft, "1")), teacher),
        "ASSESSMENT_ITEM_NOT_READY",
        "/items/0/questionId");
    String foreign = question(other, "READY");
    problem(
        request("PUT", path, body(0, item(foreign, "1")), teacher),
        "ASSESSMENT_ITEM_NOT_FOUND",
        "/items/0/questionId");
    assertThat(request("GET", path, null, other).statusCode()).isEqualTo(404);
    assertThat(request("PUT", path, body(0), other).statusCode()).isEqualTo(404);
    jdbc.update("UPDATE questionbank.questions SET visibility='LICENSED' WHERE id=?::uuid", ready);
    problem(
        request("PUT", path, body(0, item(ready, "1")), teacher),
        "ASSESSMENT_ITEM_LICENSE_REQUIRED",
        "/items/0/questionId");
  }

  @Test
  void roleOverridesMembershipAndRedactedReviewerContent() throws Exception {
    Session teacher = register("TEACHING");
    String path = assessment(teacher), ready = question(teacher, "READY");
    assertThat(request("PUT", path, body(0, item(ready, "1")), teacher).statusCode())
        .isEqualTo(200);
    Session student = register("LEARNING");
    assertThat(request("GET", path, null, student).statusCode()).isEqualTo(403);
    assertThat(request("PUT", path, body(1), student).statusCode()).isEqualTo(403);
    jdbc.update(
        "INSERT INTO identity.account_permission_overrides(account_id,workspace_id,permission_code,effect) SELECT account_id,workspace_id,'ASSESSMENT_MANAGE','DENY' FROM identity.memberships WHERE workspace_id=?::uuid",
        teacher.tenant());
    assertThat(request("PUT", path, body(1), teacher).statusCode()).isEqualTo(403);
    jdbc.update(
        "DELETE FROM identity.account_permission_overrides WHERE workspace_id=?::uuid",
        teacher.tenant());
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
    assertThat(request("PUT", path, body(1), teacher).statusCode()).isEqualTo(403);
    jdbc.update("UPDATE questionbank.questions SET visibility='LICENSED' WHERE id=?::uuid", ready);
    JsonNode view = data(request("GET", path, null, teacher));
    assertThat(view.path("itemCount").asInt()).isEqualTo(1);
    assertThat(view.path("items").get(0).path("question").isNull()).isTrue();
    jdbc.update("DELETE FROM identity.memberships WHERE workspace_id=?::uuid", teacher.tenant());
    assertThat(request("GET", path, null, teacher).statusCode()).isEqualTo(403);
  }

  @Test
  void concurrentDifferentWritesPersistOneVersion() throws Exception {
    Session teacher = register("TEACHING");
    String path = assessment(teacher);
    String a = question(teacher, "READY"), b = question(teacher, "READY");
    CompletableFuture<HttpResponse<String>> first =
        client.sendAsync(
            build("PUT", path, body(0, item(a, "1")), teacher),
            HttpResponse.BodyHandlers.ofString());
    CompletableFuture<HttpResponse<String>> second =
        client.sendAsync(
            build("PUT", path, body(0, item(b, "1")), teacher),
            HttpResponse.BodyHandlers.ofString());
    assertThat(List.of(first.join().statusCode(), second.join().statusCode()))
        .containsExactlyInAnyOrder(200, 409);
    JsonNode view = data(request("GET", path, null, teacher));
    assertThat(view.path("itemsVersion").asInt()).isEqualTo(1);
    assertThat(view.path("items").size()).isEqualTo(1);
  }

  @Test
  void validatesPointsAndPinsReadyHistoryButRequiresNewReferencesToBeCurrent() throws Exception {
    Session teacher = register("TEACHING");
    String path = assessment(teacher), id = question(teacher, "READY");
    for (String points : List.of("0", "100.01", "0.001")) {
      HttpResponse<String> invalid = request("PUT", path, body(0, item(id, points)), teacher);
      assertThat(invalid.statusCode()).as(invalid.body()).isEqualTo(422);
      assertThat(json.readTree(invalid.body()).path("errors").get(0).path("field").asString())
          .isEqualTo("/items/0/points");
    }
    assertThat(request("PUT", path, body(0, item(id, "1")), teacher).statusCode()).isEqualTo(200);
    String changed =
        """
      {"content":"Tính 2+2", "type":"SHORT_ANSWER", "answerItems":[], "shortAnswer":"4", "shortAnswerMaxLength":4,
      "subject":"Toán", "expectedTimeSeconds":60, "cognitiveLevel":"NHAN_BIET",  "visibility":"PRIVATE", "concepts":["addition"], "expectedVersion":2}
      """;
    HttpResponse<String> revision = request("PATCH", "/api/v1/questions/" + id, changed, teacher);
    assertThat(revision.statusCode()).as(revision.body()).isEqualTo(200);
    HttpResponse<String> retained = request("PUT", path, body(1, item(id, "2")), teacher);
    assertThat(retained.statusCode()).as(retained.body()).isEqualTo(200);
    assertThat(data(retained).path("items").get(0).path("questionVersion").asInt()).isEqualTo(2);
    assertThat(data(retained).path("items").get(0).path("latestQuestionVersion").asInt())
        .isEqualTo(3);
    String fresh = assessment(teacher);
    problem(
        request("PUT", fresh, body(0, item(id, "1")), teacher),
        "ASSESSMENT_ITEM_VERSION_OUTDATED",
        "/items/0/questionVersion");
    String current = item(id, "1").replace("\"questionVersion\":2", "\"questionVersion\":3");
    assertThat(request("PUT", fresh, body(0, current), teacher).statusCode()).isEqualTo(200);
    assertThat(request("PUT", path, body(2), teacher).statusCode()).isEqualTo(200);
    assertThat(data(request("GET", path, null, teacher)).path("items").isEmpty()).isTrue();
  }

  @Test
  void deniesAnotherTeachersPrivateQuestionAndMissingContentPermission() throws Exception {
    Session author = register("TEACHING"), peer = register("TEACHING");
    String privateId = question(author, "READY"), path = assessment(author);
    UUID peerAccount =
        jdbc.queryForObject(
            "SELECT account_id FROM identity.memberships WHERE workspace_id=?::uuid LIMIT 1",
            UUID.class,
            peer.tenant());
    jdbc.update(
        "INSERT INTO identity.memberships(id,account_id,workspace_id,role,status) VALUES (?::uuid,?::uuid,?::uuid,'TEACHER','ACTIVE')",
        UUID.randomUUID().toString(),
        peerAccount.toString(),
        author.tenant());
    String peerEmail =
        jdbc.queryForObject(
            "SELECT email FROM identity.accounts WHERE id=?::uuid",
            String.class,
            peerAccount.toString());
    HttpResponse<String> login =
        request(
            "POST",
            "/api/v1/auth/login",
            json.writeValueAsString(
                Map.of("email", peerEmail, "password", "long-test-password-123")),
            null);
    assertThat(login.statusCode()).as(login.body()).isEqualTo(200);
    Session inWorkspace = new Session(data(login).path("accessToken").asString(), author.tenant());
    problem(
        request("PUT", path, body(0, item(privateId, "1")), inWorkspace),
        "ASSESSMENT_ITEM_NOT_FOUND",
        "/items/0/questionId");
    assertThat(request("PUT", path, body(0, item(privateId, "1")), author).statusCode())
        .isEqualTo(200);
    JsonNode redacted = data(request("GET", path, null, inWorkspace));
    assertThat(redacted.path("itemCount").asInt()).isEqualTo(1);
    assertThat(redacted.path("items").get(0).path("question").isNull()).isTrue();
    jdbc.update(
        "INSERT INTO identity.account_permission_overrides(account_id,workspace_id,permission_code,effect) SELECT account_id,workspace_id,'CONTENT_READ','DENY' FROM identity.memberships WHERE workspace_id=?::uuid AND account_id=?::uuid",
        author.tenant(),
        peerAccount.toString());
    assertThat(request("PUT", path, body(1), inWorkspace).statusCode()).isEqualTo(403);
    assertThat(data(request("GET", path, null, inWorkspace)).path("itemCount").asInt())
        .isEqualTo(1);
  }

  @Test
  void publishedAssessmentsAreReadOnly() throws Exception {
    Session teacher = register("TEACHING");
    String path = assessment(teacher);
    jdbc.update(
        "UPDATE assessment.assessments SET status='PUBLISHED' WHERE id=?::uuid",
        path.split("/")[4]);
    assertThat(request("GET", path, null, teacher).statusCode()).isEqualTo(200);
    HttpResponse<String> denied = request("PUT", path, body(0), teacher);
    assertThat(denied.statusCode()).as(denied.body()).isEqualTo(409);
    assertThat(json.readTree(denied.body()).path("code").asString())
        .isEqualTo("ASSESSMENT_NOT_EDITABLE");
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
            "composition-" + UUID.randomUUID() + "@example.test",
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
