package com.ems.teachmate.assessment;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.TestcontainersConfiguration;
import java.net.URI;
import java.net.http.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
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
class AssessmentPolicyApiTests {
  @Value("${local.server.port}")
  int port;

  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate jdbc;
  private final HttpClient client = HttpClient.newHttpClient();
  private static final String POLICY =
      """
      {"durationSeconds":3600,"maxAttempts":2,"feedbackMode":"AFTER_WINDOW",
      "shuffleQuestions":true,"shuffleAnswers":false,"opensAt":"2026-10-17T08:00:00+07:00",
      "closesAt":"2026-10-17T10:00:00+07:00","reconnectGraceSeconds":60}
      """;

  @Test
  void configureReplayHistoryValidationAndPreview() throws Exception {
    Session teacher = register("TEACHING");
    String id = UUID.randomUUID().toString();
    String path = "/api/v1/assessments/" + id;
    HttpResponse<String> created = request("PUT", path, body(0, POLICY), teacher);
    assertThat(created.statusCode()).as(created.body()).isEqualTo(200);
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
    assertThat(json.readTree(invalid.body()).path("correlationId").asString()).isNotBlank();
    assertThat(
            request("PUT", path, body(2, POLICY.replace("\"maxAttempts\":2,", "")), teacher)
                .statusCode())
        .isEqualTo(422);
    assertThat(request("POST", "/api/v1/assessments/policy-previews", POLICY, teacher).statusCode())
        .isEqualTo(200);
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
            request("PUT", path, body(2, POLICY.replace("AFTER_WINDOW", "UNKNOWN")), teacher)
                .statusCode())
        .isEqualTo(400);
    assertThat(request("PUT", path, "{", teacher).statusCode()).isEqualTo(400);
    assertThat(request("GET", "/api/v1/assessments", null, teacher).body()).contains(id);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE assessment.policy_snapshots SET max_attempts=3 WHERE assessment_id=?::uuid",
                    id))
        .isInstanceOf(org.springframework.dao.DataAccessException.class);
  }

  @Test
  void tenantRoleAndRevocationBoundaries() throws Exception {
    Session a = register("TEACHING");
    Session b = register("TEACHING");
    String path = "/api/v1/assessments/" + UUID.randomUUID();
    assertThat(request("PUT", path, body(0, POLICY), a).statusCode()).isEqualTo(200);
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
  void concurrentEditsCreateOnlyOneNewVersion() throws Exception {
    Session teacher = register("TEACHING");
    String id = UUID.randomUUID().toString();
    String path = "/api/v1/assessments/" + id;
    assertThat(request("PUT", path, body(0, POLICY), teacher).statusCode()).isEqualTo(200);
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
    return "{\"title\":\"Đề Toán\",\"expectedVersion\":" + version + ",\"policy\":" + policy + "}";
  }

  private JsonNode data(HttpResponse<String> response) {
    return json.readTree(response.body()).path("data");
  }

  private Session register(String intent) throws Exception {
    HttpResponse<String> response =
        request(
            "POST",
            "/api/v1/auth/register",
            json.writeValueAsString(
                Map.of(
                    "email",
                    "policy-" + UUID.randomUUID() + "@example.test",
                    "password",
                    "long-test-password-123",
                    "intent",
                    intent)),
            null);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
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
