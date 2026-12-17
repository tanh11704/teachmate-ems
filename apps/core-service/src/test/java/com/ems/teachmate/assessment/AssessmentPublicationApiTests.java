package com.ems.teachmate.assessment;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verifyNoInteractions;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.assessment.application.port.out.ItemResponseSource;
import com.ems.teachmate.assessment.domain.model.FinalizedItemResponse;
import com.ems.teachmate.questionbank.application.port.out.QuestionRevisionStore;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import com.ems.teachmate.support.TestConcepts;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.*;

@Import({TestcontainersConfiguration.class, AssessmentPublicationApiTests.AttemptsConfig.class})
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AssessmentPublicationApiTests {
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
      "shuffleQuestions":true,"shuffleAnswers":false,"opensAt":"2099-10-17T08:00:00+07:00",
      "closesAt":"2099-10-17T10:00:00+07:00","reconnectGraceSeconds":60}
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
 "subject":"Toán", "expectedTimeSeconds":60, "cognitiveLevel":"NHAN_BIET",  "visibility":"PRIVATE", "concepts":[],"conceptIds":["%s"]}
 """
                .formatted(
                    TestConcepts.concept(
                        jdbc, UUID.fromString(teacher.tenant()), "addition", "ACTIVE")),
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

  @org.springframework.boot.test.context.TestConfiguration
  static class AttemptsConfig {
    @org.springframework.context.annotation.Bean
    @org.springframework.context.annotation.Primary
    TestAttempts testAttempts() {
      return new TestAttempts();
    }
  }

  static class TestAttempts
      implements com.ems.teachmate.assessment.application.port.out.AttemptActivity {
    final Set<UUID> ids = ConcurrentHashMap.newKeySet();

    public boolean hasAttempts(com.ems.teachmate.tenancy.domain.TenantContext tenant, UUID id) {
      return ids.contains(id);
    }
  }

  @Autowired TestAttempts attempts;

  @MockitoSpyBean("attemptItemResponseSource")
  ItemResponseSource itemResponses;

  @MockitoSpyBean QuestionRevisionStore questionRevisions;

  private String publishBody(int policy, int items) {
    return "{\"expectedPolicyVersion\":" + policy + ",\"expectedItemsVersion\":" + items + "}";
  }

  private String readyAssessment(Session teacher) throws Exception {
    String path = assessment(teacher);
    String question = question(teacher, "READY");
    HttpResponse<String> saved = request("PUT", path, body(0, item(question, "2")), teacher);
    assertThat(saved.statusCode()).as(saved.body()).isEqualTo(200);
    return path.substring(0, path.length() - 6);
  }

  @Test
  void publishesReplaysPinsAndPreservesRevisionWhenDraftChanges() throws Exception {
    Session teacher = register("TEACHING");
    String path = readyAssessment(teacher);
    HttpResponse<String> readiness = request("GET", path + "/publication-readiness", null, teacher);
    assertThat(readiness.statusCode()).as(readiness.body()).isEqualTo(200);
    assertThat(data(readiness).path("blockers").isEmpty()).isTrue();
    String publication = UUID.randomUUID().toString();
    String url = path + "/publications/" + publication;
    HttpResponse<String> created = request("PUT", url, publishBody(1, 1), teacher);
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    assertThat(data(created).path("revisionNumber").asInt()).isEqualTo(1);
    assertThat(data(request("GET", path, null, teacher)).path("status").asString())
        .isEqualTo("PUBLISHED");
    assertThat(request("PUT", url, publishBody(1, 1), teacher).statusCode()).isEqualTo(200);
    assertThat(
            data(
                request(
                    "PUT",
                    path + "/publications/" + UUID.randomUUID(),
                    publishBody(1, 1),
                    teacher)))
        .isEqualTo(data(created));
    assertThat(request("PUT", url, publishBody(2, 1), teacher).statusCode()).isEqualTo(409);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM questionbank.question_publications WHERE workspace_id=?::uuid AND assessment_id=?::uuid",
                Integer.class,
                teacher.tenant(),
                publication))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM platform.domain_event_outbox WHERE event_type='assessment.published' AND aggregate_id=?::uuid",
                Integer.class,
                path.split("/")[4]))
        .isEqualTo(1);
    JsonNode event =
        json.readTree(
            jdbc.queryForObject(
                "SELECT payload FROM platform.domain_event_outbox WHERE aggregate_id=?::uuid AND event_type='assessment.published'",
                String.class,
                path.split("/")[4]));
    assertThat(event.path("payload").path("publicationId").asString()).isEqualTo(publication);
    assertThat(event.path("payload").path("target").isEmpty()).isTrue();
    assertThat(event.toString()).doesNotContain("shortAnswer", "gradingGuide");
    String questionId = data(created).path("items").get(0).path("questionId").asString();
    HttpResponse<String> questionEdit =
        request(
            "PATCH",
            "/api/v1/questions/" + questionId,
            """
        {"content":"Tính 2+2", "type":"SHORT_ANSWER", "answerItems":[], "shortAnswer":"4", "shortAnswerMaxLength":4,
        "subject":"Toán", "expectedTimeSeconds":60, "cognitiveLevel":"NHAN_BIET", "visibility":"PRIVATE", "concepts":[], "expectedVersion":2}
        """,
            teacher);
    assertThat(questionEdit.statusCode()).as(questionEdit.body()).isEqualTo(200);
    String changedItem =
        item(questionId, "3").replace("\"questionVersion\":2", "\"questionVersion\":3");
    assertThat(request("PUT", path + "/items", body(1, changedItem), teacher).statusCode())
        .isEqualTo(200);
    assertThat(
            data(request("GET", url, null, teacher))
                .path("items")
                .get(0)
                .path("questionVersion")
                .asInt())
        .isEqualTo(2);
    HttpResponse<String> edited =
        request(
            "PUT",
            path,
            "{\"title\":\"Đề sửa\",\"type\":\"QUIZ\",\"expectedVersion\":1,\"policy\":"
                + POLICY
                + "}",
            teacher);
    assertThat(edited.statusCode()).as(edited.body()).isEqualTo(200);
    assertThat(data(request("GET", url, null, teacher))).isEqualTo(data(created));
    HttpResponse<String> second =
        request("PUT", path + "/publications/" + UUID.randomUUID(), publishBody(2, 2), teacher);
    assertThat(second.statusCode()).as(second.body()).isEqualTo(201);
    assertThat(data(second).path("revisionNumber").asInt()).isEqualTo(2);
    for (String table : List.of("assessment_publications", "assessment_publication_items")) {
      String key = table.equals("assessment_publications") ? "id" : "publication_id";
      assertThatThrownBy(
              () ->
                  jdbc.update(
                      "UPDATE assessment."
                          + table
                          + " SET "
                          + key
                          + "="
                          + key
                          + " WHERE "
                          + key
                          + "=?::uuid",
                      publication))
          .isInstanceOf(org.springframework.dao.DataAccessException.class);
      assertThatThrownBy(
              () ->
                  jdbc.update(
                      "DELETE FROM assessment." + table + " WHERE " + key + "=?::uuid",
                      publication))
          .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }
  }

  @Test
  void concurrentDoubleClickCreatesOnePublicationAndOneEvent() throws Exception {
    Session teacher = register("TEACHING");
    String path = readyAssessment(teacher);
    ExecutorService executor = Executors.newFixedThreadPool(2);
    try {
      Callable<HttpResponse<String>> publish =
          () ->
              request(
                  "PUT", path + "/publications/" + UUID.randomUUID(), publishBody(1, 1), teacher);
      List<Future<HttpResponse<String>>> responses = executor.invokeAll(List.of(publish, publish));
      HttpResponse<String> first = responses.get(0).get(), second = responses.get(1).get();
      assertThat(List.of(first.statusCode(), second.statusCode()))
          .containsExactlyInAnyOrder(200, 201);
      assertThat(data(first).path("id")).isEqualTo(data(second).path("id"));
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM assessment.assessment_publications WHERE workspace_id=?::uuid AND assessment_id=?::uuid",
                  Integer.class,
                  teacher.tenant(),
                  path.split("/")[4]))
          .isEqualTo(1);
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM platform.domain_event_outbox WHERE tenant_id=?::uuid AND aggregate_id=?::uuid AND event_type='assessment.published'",
                  Integer.class,
                  teacher.tenant(),
                  path.split("/")[4]))
          .isEqualTo(1);
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  void attemptFakeRejectsIncreasedFeedbackWith409AndNoNewWrites() throws Exception {
    Session teacher = register("TEACHING");
    String path = readyAssessment(teacher);
    assertThat(
            request("PUT", path + "/publications/" + UUID.randomUUID(), publishBody(1, 1), teacher)
                .statusCode())
        .isEqualTo(201);
    attempts.ids.add(UUID.fromString(path.split("/")[4]));
    String next = POLICY.replace("SCORE_AND_CORRECTNESS", "FULL_EXPLANATION");
    assertThat(
            request(
                    "PUT",
                    path,
                    "{\"title\":\"Đề\",\"type\":\"QUIZ\",\"expectedVersion\":1,\"policy\":"
                        + next
                        + "}",
                    teacher)
                .statusCode())
        .isEqualTo(200);
    HttpResponse<String> blocked =
        request("PUT", path + "/publications/" + UUID.randomUUID(), publishBody(2, 1), teacher);
    assertThat(blocked.statusCode()).as(blocked.body()).isEqualTo(409);
    assertThat(json.readTree(blocked.body()).path("errors").get(0).path("field").asString())
        .isEqualTo("/policy/feedbackDetailLevel");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM assessment.assessment_publications WHERE workspace_id=?::uuid AND assessment_id=?::uuid",
                Integer.class,
                teacher.tenant(),
                path.split("/")[4]))
        .isEqualTo(1);
  }

  @Test
  void emptyClosedUnreadyAndOutdatedItemsAreRejectedBeforePins() throws Exception {
    Session teacher = register("TEACHING");
    String path = assessment(teacher).replace("/items", "");
    HttpResponse<String> empty =
        request("PUT", path + "/publications/" + UUID.randomUUID(), publishBody(1, 1), teacher);
    assertThat(empty.statusCode()).isEqualTo(409); // expected list version does not exist yet
    String q = question(teacher, "READY");
    assertThat(request("PUT", path + "/items", body(0, item(q, "1")), teacher).statusCode())
        .isEqualTo(200);
    // Question edits create a new immutable revision, making the selected version stale.
    HttpResponse<String> transitioned =
        request(
            "POST",
            "/api/v1/questions/" + q + "/lifecycle-transitions",
            "{\"targetLifecycle\":\"ARCHIVED\",\"expectedVersion\":2}",
            teacher);
    assertThat(transitioned.statusCode()).as(transitioned.body()).isEqualTo(200);
    HttpResponse<String> blocked =
        request("PUT", path + "/publications/" + UUID.randomUUID(), publishBody(1, 1), teacher);
    assertThat(blocked.statusCode()).as(blocked.body()).isEqualTo(422);
    assertThat(json.readTree(blocked.body()).path("errors").isEmpty()).isFalse();
    String closed = POLICY.replace("2099-10-17", "2020-10-17");
    assertThat(
            request(
                    "PUT",
                    path,
                    "{\"title\":\"Đề\",\"type\":\"QUIZ\",\"expectedVersion\":1,\"policy\":"
                        + closed
                        + "}",
                    teacher)
                .statusCode())
        .isEqualTo(200);
    assertThat(
            request("PUT", path + "/publications/" + UUID.randomUUID(), publishBody(2, 1), teacher)
                .statusCode())
        .isEqualTo(422);
  }

  @Test
  void foreignTenantCannotReadOrPublish() throws Exception {
    Session teacher = register("TEACHING"), other = register("TEACHING");
    String path = readyAssessment(teacher);
    String publication = path + "/publications/" + UUID.randomUUID();
    assertThat(request("PUT", publication, publishBody(1, 1), teacher).statusCode()).isEqualTo(201);
    assertThat(request("GET", path + "/publication-readiness", null, other).statusCode())
        .isEqualTo(404);
    assertThat(request("GET", publication, null, other).statusCode()).isEqualTo(404);
    assertThat(request("PUT", publication, publishBody(1, 1), other).statusCode()).isEqualTo(404);
  }

  @Test
  void studentReviewerRevokedAuthorAndSuspendedMembershipCannotPublish() throws Exception {
    Session teacher = register("TEACHING"), student = register("LEARNING");
    String path = readyAssessment(teacher);
    String url = path + "/publications/" + UUID.randomUUID();
    assertThat(request("GET", path + "/publication-readiness", null, student).statusCode())
        .isEqualTo(403);
    assertThat(request("PUT", url, publishBody(1, 1), student).statusCode()).isEqualTo(403);
    jdbc.update(
        "INSERT INTO identity.account_permission_overrides(account_id,workspace_id,permission_code,effect) SELECT account_id,workspace_id,'CONTENT_AUTHOR','DENY' FROM identity.memberships WHERE workspace_id=?::uuid",
        teacher.tenant());
    assertThat(request("PUT", url, publishBody(1, 1), teacher).statusCode()).isEqualTo(403);
    jdbc.update(
        "DELETE FROM identity.account_permission_overrides WHERE workspace_id=?::uuid",
        teacher.tenant());
    jdbc.update(
        "UPDATE identity.memberships SET role='REVIEWER' WHERE workspace_id=?::uuid",
        teacher.tenant());
    HttpResponse<String> read = request("GET", path + "/publication-readiness", null, teacher);
    assertThat(read.statusCode()).as(read.body()).isEqualTo(200);
    assertThat(request("PUT", url, publishBody(1, 1), teacher).statusCode()).isEqualTo(403);
    jdbc.update(
        "UPDATE identity.memberships SET status='SUSPENDED' WHERE workspace_id=?::uuid",
        teacher.tenant());
    assertThat(request("GET", path + "/publication-readiness", null, teacher).statusCode())
        .isEqualTo(403);
    assertThat(request("PUT", url, publishBody(1, 1), teacher).statusCode()).isEqualTo(403);
  }

  @Test
  void licenseAndPrivateVisibilityAreReadinessBlockers() throws Exception {
    Session author = register("TEACHING"), peer = register("TEACHING");
    String path = readyAssessment(author);
    String q =
        data(request("GET", path + "/items", null, author))
            .path("items")
            .get(0)
            .path("questionId")
            .asString();
    jdbc.update("UPDATE questionbank.questions SET visibility='LICENSED' WHERE id=?::uuid", q);
    HttpResponse<String> blocked =
        request("PUT", path + "/publications/" + UUID.randomUUID(), publishBody(1, 1), author);
    assertThat(blocked.statusCode()).as(blocked.body()).isEqualTo(422);
    assertThat(json.readTree(blocked.body()).path("errors").get(0).path("code").asString())
        .isEqualTo("ASSESSMENT_ITEM_LICENSE_REQUIRED");
    jdbc.update("UPDATE questionbank.questions SET visibility='PRIVATE' WHERE id=?::uuid", q);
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
    Session inWorkspace = new Session(data(login).path("accessToken").asString(), author.tenant());
    HttpResponse<String> readiness =
        request("GET", path + "/publication-readiness", null, inWorkspace);
    assertThat(readiness.statusCode()).as(readiness.body()).isEqualTo(200);
    assertThat(data(readiness).path("blockers").get(0).path("code").asString())
        .isEqualTo("ITEM_NOT_FOUND");
    assertThat(
            request(
                    "PUT",
                    path + "/publications/" + UUID.randomUUID(),
                    publishBody(1, 1),
                    inWorkspace)
                .statusCode())
        .isEqualTo(422);
  }

  @Test
  void emptyAndDraftQuestionListsReturnStructured422BeforeWrites() throws Exception {
    Session teacher = register("TEACHING");
    String itemsPath = assessment(teacher), path = itemsPath.replace("/items", "");
    assertThat(request("PUT", itemsPath, body(0), teacher).statusCode()).isEqualTo(200);
    HttpResponse<String> empty =
        request("PUT", path + "/publications/" + UUID.randomUUID(), publishBody(1, 1), teacher);
    assertThat(empty.statusCode()).as(empty.body()).isEqualTo(422);
    assertThat(json.readTree(empty.body()).path("errors").get(0).path("field").asString())
        .isEqualTo("/items");
    String draft = question(teacher, "DRAFT");
    jdbc.update(
        "INSERT INTO assessment.assessment_items(workspace_id,assessment_id,position,question_id,question_version,points,added_by,added_at) SELECT workspace_id,id,1,?::uuid,1,1,owner_id,now() FROM assessment.assessments WHERE workspace_id=?::uuid AND id=?::uuid",
        draft,
        teacher.tenant(),
        path.split("/")[4]);
    HttpResponse<String> invalid =
        request("PUT", path + "/publications/" + UUID.randomUUID(), publishBody(1, 1), teacher);
    assertThat(invalid.statusCode()).as(invalid.body()).isEqualTo(422);
    assertThat(json.readTree(invalid.body()).path("errors").get(0).path("code").asString())
        .isEqualTo("ASSESSMENT_ITEM_NOT_READY");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM assessment.assessment_publications WHERE workspace_id=?::uuid AND assessment_id=?::uuid",
                Integer.class,
                teacher.tenant(),
                path.split("/")[4]))
        .isZero();
  }

  private JsonNode data(HttpResponse<String> response) {
    return json.readTree(response.body()).path("data");
  }

  @Test
  void itemAnalysisWithoutSourceReturnsNoStatisticsOrCoverage() throws Exception {
    Session teacher = register("TEACHING");
    String path = readyAssessment(teacher);
    UUID assessmentId = UUID.fromString(path.substring(path.lastIndexOf('/') + 1));
    UUID publicationId = UUID.randomUUID();
    String publication = path + "/publications/" + publicationId;
    assertThat(request("PUT", publication, publishBody(1, 1), teacher).statusCode()).isEqualTo(201);
    doReturn(Optional.empty())
        .when(itemResponses)
        .findFinalized(UUID.fromString(teacher.tenant()), assessmentId, publicationId);

    HttpResponse<String> response = request("GET", publication + "/item-analysis", null, teacher);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    JsonNode report = data(response);
    assertThat(report.path("dataSourceStatus").asString()).isEqualTo("NOT_CONNECTED");
    assertThat(report.path("statistics").isNull()).isTrue();
    assertThat(report.path("blueprintCoverage").isNull()).isTrue();
    assertThat(response.body()).doesNotContain("confidence", "correctRate", "discrimination");
  }

  @Test
  void itemAnalysisCombinesFinalizedRowsAndPinnedBlueprintWithoutGradingKeys() throws Exception {
    Session teacher = register("TEACHING");
    UUID workspace = UUID.fromString(teacher.tenant());
    UUID concept = TestConcepts.concept(jdbc, workspace, "Phương trình bậc nhất", "ACTIVE");
    String path = assessment(teacher).replace("/items", "");
    UUID assessmentId = UUID.fromString(path.substring(path.lastIndexOf('/') + 1));
    UUID choiceId = analysisQuestion(teacher, concept, "Câu thứ nhất");
    UUID comparisonId = analysisQuestion(teacher, concept, "Câu thứ hai");

    HttpResponse<String> blueprint =
        request(
            "PUT",
            path + "/blueprint",
            """
        {"expectedBlueprintVersion":0,"pointsPerItem":1,"cells":[
          {"conceptId":"%s","cognitiveLevel":"NHAN_BIET","questionCount":2}]}
        """
                .formatted(concept),
            teacher);
    assertThat(blueprint.statusCode()).as(blueprint.body()).isEqualTo(200);
    HttpResponse<String> generated =
        request(
            "PUT",
            path + "/blueprint-generations/" + UUID.randomUUID(),
            "{\"blueprintVersion\":1,\"expectedItemsVersion\":0,\"seed\":42}",
            teacher);
    assertThat(generated.statusCode()).as(generated.body()).isEqualTo(201);
    assertThat(data(generated).path("status").asString()).isEqualTo("APPLIED");

    UUID publicationId = UUID.randomUUID();
    String publication = path + "/publications/" + publicationId;
    HttpResponse<String> published = request("PUT", publication, publishBody(1, 1), teacher);
    assertThat(published.statusCode()).as(published.body()).isEqualTo(201);
    List<String> expectedOrder =
        data(published)
            .path("items")
            .valueStream()
            .map(row -> row.path("questionId").asString())
            .toList();
    // Changing the working-copy matrix must not change coverage of this publication.
    assertThat(
            request(
                    "PUT",
                    path + "/blueprint",
                    """
        {"expectedBlueprintVersion":1,"pointsPerItem":1,"cells":[
          {"conceptId":"%s","cognitiveLevel":"NHAN_BIET","questionCount":3}]}
        """
                        .formatted(concept),
                    teacher)
                .statusCode())
        .isEqualTo(200);

    List<FinalizedItemResponse> rows = new ArrayList<>();
    for (int index = 0; index < 40; index++) {
      UUID attempt = UUID.randomUUID();
      boolean correct = index < 30;
      rows.add(result(attempt, choiceId, correct, 2));
      rows.add(result(attempt, comparisonId, correct, 2));
      if (index == 0) rows.add(result(attempt, choiceId, false, 1));
    }
    doReturn(Optional.of(rows))
        .when(itemResponses)
        .findFinalized(workspace, assessmentId, publicationId);
    HttpResponse<String> response = request("GET", publication + "/item-analysis", null, teacher);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    JsonNode report = data(response);
    assertThat(report.path("dataSourceStatus").asString()).isEqualTo("CONNECTED");
    JsonNode statistics = report.path("statistics");
    assertThat(statistics.path("attemptSampleSize").asInt()).isEqualTo(40);
    JsonNode items = statistics.path("items");
    assertThat(items.valueStream().map(AssessmentPublicationApiTests::analysisQuestionId))
        .containsExactlyElementsOf(expectedOrder);
    JsonNode item = findAnalyzedQuestion(items, choiceId);
    assertThat(item.path("question").path("questionVersion").asInt()).isEqualTo(2);
    assertThat(item.path("correctRate").asDouble()).isEqualTo(0.75);
    assertThat(item.path("discrimination").asDouble()).isCloseTo(1, within(1e-9));
    assertThat(item.path("sampleSize").asInt()).isEqualTo(40);
    assertThat(item.path("confidence").asString()).isEqualTo("SUFFICIENT_SAMPLE");
    assertThat(item.path("distribution").path("choices").get(0).path("count").asInt())
        .isEqualTo(30);
    assertThat(report.path("blueprintCoverage").path("blueprintVersion").asInt()).isEqualTo(1);
    JsonNode cell = report.path("blueprintCoverage").path("cells").get(0);
    assertThat(cell.path("conceptLabel").asString()).isEqualTo("Phương trình bậc nhất");
    assertThat(cell.path("requestedCount").asInt()).isEqualTo(2);
    assertThat(cell.path("publishedCount").asInt()).isEqualTo(2);
    assertThat(response.body())
        .doesNotContain("\"correct\"", "isCorrect", "attemptId", "gradingKey");

    doReturn(Optional.of(List.of(result(UUID.randomUUID(), choiceId, true, 2))))
        .when(itemResponses)
        .findFinalized(workspace, assessmentId, publicationId);
    JsonNode limited =
        data(request("GET", publication + "/item-analysis", null, teacher))
            .path("statistics")
            .path("items");
    assertThat(limited.valueStream().map(AssessmentPublicationApiTests::analysisQuestionId))
        .containsExactlyElementsOf(expectedOrder);
    JsonNode flagged = findAnalyzedQuestion(limited, choiceId);
    assertThat(flagged.path("sampleSize").asInt()).isEqualTo(1);
    assertThat(flagged.path("correctRate").isNull()).isTrue();
    assertThat(flagged.path("discrimination").isNull()).isTrue();
    assertThat(flagged.path("confidence").asString()).isEqualTo("INSUFFICIENT_DATA");
    assertThat(flagged.path("flags").toString()).contains("SMALL_SAMPLE", "EXTREME_SCORES");
  }

  @Test
  void itemAnalysisFailsClosedWhenAPinnedQuestionIsMissing() throws Exception {
    Session teacher = register("TEACHING");
    String path = readyAssessment(teacher);
    UUID workspace = UUID.fromString(teacher.tenant());
    UUID assessmentId = UUID.fromString(path.substring(path.lastIndexOf('/') + 1));
    UUID publicationId = UUID.randomUUID();
    String publication = path + "/publications/" + publicationId;
    HttpResponse<String> published = request("PUT", publication, publishBody(1, 1), teacher);
    assertThat(published.statusCode()).as(published.body()).isEqualTo(201);
    UUID questionId =
        UUID.fromString(data(published).path("items").get(0).path("questionId").asString());
    doReturn(Optional.of(List.of(result(UUID.randomUUID(), questionId, true, 1))))
        .when(itemResponses)
        .findFinalized(workspace, assessmentId, publicationId);
    doReturn(Map.of())
        .when(questionRevisions)
        .publishedSnapshots(workspace, publicationId, List.of(questionId));

    HttpResponse<String> response = request("GET", publication + "/item-analysis", null, teacher);

    assertThat(response.statusCode()).as(response.body()).isEqualTo(404);
    JsonNode problem = json.readTree(response.body());
    assertThat(problem.path("code").asString()).isEqualTo("ASSESSMENT_NOT_FOUND");
    assertThat(problem.path("correlationId").asString()).isNotBlank();
    assertThat(problem.has("statistics")).isFalse();
  }

  private static String analysisQuestionId(JsonNode item) {
    return item.path("question").path("questionId").asString();
  }

  private static JsonNode findAnalyzedQuestion(JsonNode items, UUID questionId) {
    return items
        .valueStream()
        .filter(item -> analysisQuestionId(item).equals(questionId.toString()))
        .findFirst()
        .orElseThrow();
  }

  @Test
  void itemAnalysisRejectsStudentForeignResourceMissingTenantAndRevokedMembership()
      throws Exception {
    Session teacher = register("TEACHING");
    Session other = register("TEACHING");
    Session student = register("LEARNING");
    String path = readyAssessment(teacher);
    String publication = path + "/publications/" + UUID.randomUUID();
    assertThat(request("PUT", publication, publishBody(1, 1), teacher).statusCode()).isEqualTo(201);
    String url = publication + "/item-analysis";

    UUID studentAccount =
        jdbc.queryForObject(
            "SELECT account_id FROM identity.memberships WHERE workspace_id=?::uuid LIMIT 1",
            UUID.class,
            student.tenant());
    jdbc.update(
        """
        INSERT INTO identity.memberships(id,account_id,workspace_id,role,status)
        VALUES (?,?,?::uuid,'STUDENT','ACTIVE')
        """,
        UUID.randomUUID(),
        studentAccount,
        teacher.tenant());
    HttpResponse<String> denied =
        request("GET", url, null, new Session(student.token(), teacher.tenant()));
    assertThat(denied.statusCode()).as(denied.body()).isEqualTo(403);
    assertThat(denied.body())
        .doesNotContain("statistics", "answerItems", "correctRate", "shortAnswer", "Tính 1+1");
    assertThat(denied.headers().firstValue("content-type").orElse(""))
        .contains("application/problem+json");
    assertThat(json.readTree(denied.body()).path("correlationId").asString()).isNotBlank();
    assertThat(request("GET", url, null, other).statusCode()).isEqualTo(404);
    assertThat(
            request(
                    "GET",
                    url.replace(path, "/api/v1/assessments/" + UUID.randomUUID()),
                    null,
                    teacher)
                .statusCode())
        .isEqualTo(404);
    assertThat(request("GET", url, null, new Session(teacher.token(), null)).statusCode())
        .isEqualTo(400);
    assertThat(
            request("GET", url.replace("/item-analysis", "x/item-analysis"), null, teacher)
                .statusCode())
        .isEqualTo(400);
    jdbc.update(
        "UPDATE identity.memberships SET status='SUSPENDED' WHERE workspace_id=?::uuid AND role='TEACHER'",
        teacher.tenant());
    assertThat(request("GET", url, null, teacher).statusCode()).isEqualTo(403);
    verifyNoInteractions(itemResponses);
  }

  private UUID analysisQuestion(Session teacher, UUID concept, String content) throws Exception {
    HttpResponse<String> created =
        request(
            "POST",
            "/api/v1/questions",
            """
        {"content":"%s","type":"MULTIPLE_CHOICE","answerItems":[
          {"itemKey":"A","content":"Một","correct":true},{"itemKey":"B","content":"Hai","correct":false},
          {"itemKey":"C","content":"Ba","correct":false},{"itemKey":"D","content":"Bốn","correct":false}],
          "subject":"Toán","expectedTimeSeconds":60,"cognitiveLevel":"NHAN_BIET","visibility":"PRIVATE",
          "conceptIds":["%s"],"primaryConceptId":"%s"}
        """
                .formatted(content, concept, concept),
            teacher);
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    UUID id = UUID.fromString(data(created).path("id").asString());
    HttpResponse<String> ready =
        request(
            "POST",
            "/api/v1/questions/" + id + "/lifecycle-transitions",
            "{\"targetLifecycle\":\"READY\",\"expectedVersion\":1}",
            teacher);
    assertThat(ready.statusCode()).as(ready.body()).isEqualTo(200);
    return id;
  }

  private static FinalizedItemResponse result(
      UUID attempt, UUID question, boolean correct, long version) {
    return new FinalizedItemResponse(
        attempt,
        question,
        2,
        correct ? "A" : "B",
        Map.of(),
        correct,
        correct ? BigDecimal.ONE : BigDecimal.ZERO,
        BigDecimal.ONE,
        true,
        Instant.parse("2099-10-17T03:05:00Z"),
        version);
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
