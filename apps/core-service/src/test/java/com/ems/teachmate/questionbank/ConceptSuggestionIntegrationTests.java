package com.ems.teachmate.questionbank;

import static com.ems.teachmate.support.OpenApiResponses.assertMatches;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import com.ems.teachmate.support.TestConcepts;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ConceptSuggestionIntegrationTests {
  private static final String PASSWORD = "long-test-password-123";

  @Value("${local.server.port}")
  private int port;

  @Autowired private JdbcTemplate jdbc;
  @Autowired private ObjectMapper json;
  @Autowired private RecordingAccountMailer mail;

  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void regeneratesAndSerializesConcurrentConfirmationsThenCreatesQuestionMapping()
      throws Exception {
    Session owner = teacher();
    Fixture fixture = seed(owner);
    String queuePath = fixture.path() + "/concept-suggestions";
    HttpResponse<String> initialResponse = send(owner, "GET", queuePath, null);
    assertMatches("getImportConceptSuggestions", 200, initialResponse);
    JsonNode initial = data(initialResponse);
    assertThat(initial.at("/items/0/open").isEmpty()).isTrue();
    assertThat(initial.at("/items/0/locked").asBoolean()).isFalse();

    UUID retired = generate(owner, fixture);
    UUID suggestion = generate(owner, fixture);
    assertThat(suggestion).isNotEqualTo(retired);
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM questionbank.question_import_concept_suggestions WHERE id = ?",
                String.class,
                retired))
        .isEqualTo("SUPERSEDED");

    String payload =
        """
        {"suggestionIds":["%s"]}
        """
            .formatted(suggestion);
    HttpRequest confirm = request(owner, "POST", queuePath + "/confirmations", payload);
    CompletableFuture<HttpResponse<String>> first =
        client.sendAsync(confirm, BodyHandlers.ofString());
    CompletableFuture<HttpResponse<String>> second =
        client.sendAsync(confirm, BodyHandlers.ofString());
    HttpResponse<String> firstResult = first.get(15, TimeUnit.SECONDS);
    HttpResponse<String> secondResult = second.get(15, TimeUnit.SECONDS);
    assertMatches("confirmImportConceptSuggestions", 200, firstResult);
    assertMatches("confirmImportConceptSuggestions", 200, secondResult);
    assertThat(
            new String[] {
              data(firstResult).at("/results/0/result").asString(),
              data(secondResult).at("/results/0/result").asString()
            })
        .containsExactlyInAnyOrder("CONFIRMED", "SKIPPED_LOCKED");

    JsonNode locked = data(send(owner, "GET", queuePath, null)).at("/items/0/confirmed/0");
    assertThat(locked.path("conceptId").asString()).isEqualTo(fixture.conceptId().toString());
    assertThat(locked.path("reviewedBy").asString()).isEqualTo(owner.accountId().toString());
    assertThat(locked.path("reviewMode").asString()).isEqualTo("BULK");
    assertThat(locked.path("reviewedAt").asString()).isNotBlank();
    assertThat(locked.at("/label/name").asString()).isEqualTo("Đạo hàm");
    assertThat(
            jdbc.queryForObject(
                """
        SELECT count(*) FROM questionbank.question_import_concept_suggestions
        WHERE id = ? AND origin = 'AI' AND confidence = ? AND model_version = 'lexical-concept-v1'
          AND reviewed_by = ? AND review_mode = 'BULK' AND reviewed_at IS NOT NULL
        """,
                Integer.class,
                suggestion,
                new BigDecimal("1.000"),
                owner.accountId()))
        .isEqualTo(1);

    JsonNode candidate = data(send(owner, "GET", fixture.path(), null)).at("/candidates/0");
    assertThat(candidate.at("/conceptIds/0").asString()).isEqualTo(fixture.conceptId().toString());
    assertThat(candidate.path("primaryConceptId").asString())
        .isEqualTo(fixture.conceptId().toString());
    JsonNode verified =
        data(send(
                owner,
                "POST",
                fixture.path() + "/verifications",
                """
        {"candidateIndexes":[0]}
        """))
            .get(0);
    assertThat(verified.path("result").asString()).isEqualTo("VERIFIED");
    UUID questionId = UUID.fromString(verified.path("questionId").asString());
    assertThat(
            jdbc.queryForObject(
                """
        SELECT concept_id FROM questionbank.question_concept_mappings
        WHERE question_id = ? AND is_primary
        """,
                UUID.class,
                questionId))
        .isEqualTo(fixture.conceptId());
    assertThat(
            jdbc.queryForObject(
                "SELECT import_batch FROM questionbank.questions WHERE id = ?",
                String.class,
                questionId))
        .isEqualTo(fixture.importId().toString());
    assertThat(data(send(owner, "GET", queuePath, null)).at("/items/0/candidateStatus").asString())
        .isEqualTo("VERIFIED");
  }

  @Test
  void singleReviewChecksSelectabilityAndReplacesLockedMappingDeliberately() throws Exception {
    Session owner = teacher();
    Fixture fixture = seed(owner);
    HttpResponse<String> unpublished =
        send(
            owner,
            "POST",
            fixture.path() + "/concept-suggestions/generate",
            """
        {"subjectId":"%s","source":"PLATFORM"}
        """
                .formatted(fixture.subjectId()));
    assertThat(unpublished.statusCode()).isEqualTo(422);
    assertThat(unpublished.body()).contains("QUESTION_IMPORT_SUBJECT_UNAVAILABLE", "/subjectId");
    jdbc.update(
        "UPDATE curriculum.topics SET name = 'Giải tích' WHERE subject_id = ? AND kind = 'LESSON'",
        fixture.subjectId());
    JsonNode open = generateQueue(owner, fixture).at("/items/0/open/0");
    assertThat(open.path("highConfidence").asBoolean()).isFalse();
    UUID suggestion = UUID.fromString(open.path("suggestionId").asString());
    assertThat(confirmResult(owner, fixture, suggestion)).isEqualTo("SKIPPED_LOW_CONFIDENCE");
    String mappingPath = fixture.path() + "/candidates/0/concept-mapping";
    UUID unknown = UUID.randomUUID();
    HttpResponse<String> invalid =
        send(
            owner,
            "PUT",
            mappingPath,
            """
        {"conceptIds":["%s"],"primaryConceptId":"%s"}
        """
                .formatted(unknown, fixture.conceptId()));
    assertThat(invalid.statusCode()).isEqualTo(422);
    assertThat(invalid.body()).contains("/conceptIds/0", "/primaryConceptId");
    HttpResponse<String> reviewedResponse =
        send(
            owner,
            "PUT",
            mappingPath,
            """
        {"conceptIds":["%s"],"primaryConceptId":"%s"}
        """
                .formatted(fixture.conceptId(), fixture.conceptId()));
    assertMatches("reviewImportCandidateConcepts", 200, reviewedResponse);
    JsonNode reviewed = data(reviewedResponse).at("/items/0/confirmed/0");
    assertThat(reviewed.path("suggestionId").asString()).isEqualTo(suggestion.toString());
    assertThat(reviewed.path("origin").asString()).isEqualTo("AI");
    assertThat(reviewed.path("reviewMode").asString()).isEqualTo("SINGLE");

    UUID manual = TestConcepts.concept(jdbc, owner.workspaceId(), "Giới hạn", "ACTIVE");
    JsonNode edited =
        data(send(
                owner,
                "PUT",
                mappingPath,
                """
        {"conceptIds":["%s"]}
        """
                    .formatted(manual)))
            .at("/items/0/confirmed/0");
    assertThat(edited.path("conceptId").asString()).isEqualTo(manual.toString());
    assertThat(edited.path("origin").asString()).isEqualTo("TEACHER");
    assertThat(edited.path("reviewMode").asString()).isEqualTo("SINGLE");
    assertThat(edited.path("primary").asBoolean()).isFalse();
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM questionbank.question_import_concept_suggestions WHERE id = ?",
                String.class,
                suggestion))
        .isEqualTo("SUPERSEDED");
  }

  @Test
  void hidesTheQueueFromOtherWorkspacesAndPeersAndDeniesSuspendedMembership() throws Exception {
    Session owner = teacher();
    Session other = teacher();
    Fixture fixture = seed(owner);
    String queuePath = fixture.path() + "/concept-suggestions";

    assertThat(send(other, "GET", queuePath, null).statusCode()).isEqualTo(404);
    jdbc.update(
        """
        INSERT INTO identity.memberships (id, account_id, workspace_id, role, status, created_at)
        VALUES (?, ?, ?, 'TEACHER', 'ACTIVE', now())
        """,
        UUID.randomUUID(),
        other.accountId(),
        owner.workspaceId());
    HttpResponse<String> login =
        TestAccounts.post(
            client,
            port,
            "login",
            json.writeValueAsString(Map.of("email", other.email(), "password", PASSWORD)));
    JsonNode loggedIn = data(login);
    Session peer =
        new Session(
            loggedIn.path("accessToken").asString(),
            owner.workspaceId(),
            other.accountId(),
            other.email());
    assertThat(send(peer, "GET", queuePath, null).statusCode()).isEqualTo(404);
    assertThat(send(peer, "POST", queuePath + "/generate", generateBody(fixture)).statusCode())
        .isEqualTo(404);

    jdbc.update(
        """
        UPDATE identity.memberships SET status = 'SUSPENDED' WHERE workspace_id = ? AND account_id = ?
        """,
        owner.workspaceId(),
        owner.accountId());
    assertThat(send(owner, "GET", queuePath, null).statusCode()).isEqualTo(403);
  }

  @Test
  void databaseProtectsProvenanceWithoutBlockingCurriculumOrWorkspaceDeletion() throws Exception {
    Session owner = teacher();
    Fixture fixture = seed(owner);
    UUID suggestion = generate(owner, fixture);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE questionbank.question_import_concept_suggestions SET confidence = 0.200 WHERE id = ?",
                    suggestion))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE questionbank.question_import_concept_suggestions SET model_version = 'replaced' WHERE id = ?",
                    suggestion))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
        INSERT INTO questionbank.question_import_concept_suggestions
          (id, workspace_id, import_id, candidate_index, concept_id, origin, confidence, status, created_at)
        VALUES (?, ?, ?, 0, ?, 'AI', 0.400, 'SUGGESTED', now())
        """,
                    UUID.randomUUID(),
                    owner.workspaceId(),
                    fixture.importId(),
                    UUID.randomUUID()))
        .isInstanceOf(DataIntegrityViolationException.class);

    jdbc.update("DELETE FROM curriculum.concepts WHERE id = ?", fixture.conceptId());
    JsonNode missingLabel =
        data(send(owner, "GET", fixture.path() + "/concept-suggestions", null))
            .at("/items/0/open/0/label");
    assertThat(missingLabel.isNull()).isTrue();
    assertThat(confirmResult(owner, fixture, suggestion)).isEqualTo("SKIPPED_UNAVAILABLE");
    jdbc.update("DELETE FROM organization.workspaces WHERE id = ?", owner.workspaceId());
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM questionbank.question_import_concept_suggestions WHERE import_id = ?",
                Integer.class,
                fixture.importId()))
        .isZero();
  }

  private Session teacher() throws Exception {
    String email = "concept-suggestion-" + UUID.randomUUID() + "@example.test";
    JsonNode data =
        data(TestAccounts.registerVerified(client, port, mail, email, PASSWORD, "TEACHING"));
    UUID workspace = UUID.fromString(data.at("/user/memberships/0/workspaceId").asString());
    UUID account =
        jdbc.queryForObject("SELECT id FROM identity.accounts WHERE email = ?", UUID.class, email);
    return new Session(data.path("accessToken").asString(), workspace, account, email);
  }

  private Fixture seed(Session owner) {
    UUID concept = TestConcepts.concept(jdbc, owner.workspaceId(), "Đạo hàm", "ACTIVE");
    UUID subject =
        jdbc.queryForObject(
            "SELECT subject_id FROM curriculum.concepts WHERE id = ?", UUID.class, concept);
    jdbc.update(
        """
        UPDATE curriculum.topics SET name = 'Tính đạo hàm' WHERE subject_id = ? AND kind = 'LESSON'
        """,
        subject);
    UUID batch = UUID.randomUUID();
    ObjectNode candidate =
        json.valueToTree(QuestionImportServiceTests.ready("Tính đạo hàm của hàm số."));
    candidate.remove("conceptIds");
    candidate.remove("primaryConceptId");
    jdbc.update(
        """
        INSERT INTO questionbank.question_imports
          (id, workspace_id, owner_id, file_name, content_type, object_key, request_key, source_hash,
           extractor_version, candidates, status, created_at, updated_at)
        VALUES (?, ?, ?, 'fixture.docx', 'application/test', ?, ?, 'fixture',
          'docx-parser-v1', ?, 'REVIEW_REQUIRED', now(), now())
        """,
        batch,
        owner.workspaceId(),
        owner.accountId(),
        "fixture/" + batch,
        UUID.randomUUID(),
        json.createArrayNode().add(candidate).toString());
    return new Fixture(batch, subject, concept);
  }

  private UUID generate(Session owner, Fixture fixture) throws Exception {
    JsonNode queue = generateQueue(owner, fixture);
    assertThat(queue.at("/items/0/confirmed").isEmpty()).isTrue();
    assertThat(queue.at("/items/0/open/0/highConfidence").asBoolean()).isTrue();
    return UUID.fromString(queue.at("/items/0/open/0/suggestionId").asString());
  }

  private JsonNode generateQueue(Session owner, Fixture fixture) throws Exception {
    HttpResponse<String> response =
        send(
            owner, "POST", fixture.path() + "/concept-suggestions/generate", generateBody(fixture));
    assertMatches("generateImportConceptSuggestions", 200, response);
    return data(response);
  }

  private String confirmResult(Session owner, Fixture fixture, UUID suggestion) throws Exception {
    return data(send(
            owner,
            "POST",
            fixture.path() + "/concept-suggestions/confirmations",
            """
        {"suggestionIds":["%s"]}
        """
                .formatted(suggestion)))
        .at("/results/0/result")
        .asString();
  }

  private String generateBody(Fixture fixture) {
    return """
        {"subjectId":"%s","source":"WORKSPACE"}
        """
        .formatted(fixture.subjectId());
  }

  private JsonNode data(HttpResponse<String> response) {
    assertThat(response.statusCode()).as("HTTP response: %s", response.body()).isEqualTo(200);
    return json.readTree(response.body()).path("data");
  }

  private HttpResponse<String> send(Session session, String method, String path, String body)
      throws Exception {
    return client.send(request(session, method, path, body), BodyHandlers.ofString());
  }

  private HttpRequest request(Session session, String method, String path, String body) {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + session.token())
            .header("X-Tenant-Id", session.workspaceId().toString());
    if (body != null) builder.header("Content-Type", "application/json");
    return builder
        .method(method, body == null ? BodyPublishers.noBody() : BodyPublishers.ofString(body))
        .build();
  }

  private record Session(String token, UUID workspaceId, UUID accountId, String email) {}

  private record Fixture(UUID importId, UUID subjectId, UUID conceptId) {
    String path() {
      return "/api/v1/question-imports/" + importId;
    }
  }
}
