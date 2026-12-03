package com.ems.teachmate.audit;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuditTrailApiTests {
  private static final String PATH = "/admin/audit-trail";
  private static final String EXPORT = PATH + "/export";
  private static final String CSV_HEADER =
      "occurredAt,kind,source,action,actorId,tenantId,targetType,targetId,correlationId,deliveryStatus";
  private static final UUID PLATFORM = UUID.fromString("00000000-0000-4000-8000-000000000001");
  private final HttpClient client = HttpClient.newHttpClient();

  @Value("${local.server.port}")
  int port;

  @Autowired RecordingAccountMailer mail;
  @Autowired JdbcTemplate jdbc;
  @Autowired ObjectMapper json;
  private UUID adminId;

  @AfterEach
  void revokeAdmin() {
    if (adminId != null)
      jdbc.update(
          "UPDATE identity.memberships SET status='LEFT' WHERE account_id=? AND workspace_id=?",
          adminId,
          PLATFORM);
  }

  @Test
  void rejectsAnonymousOrdinaryAndRevokedAdmin() throws Exception {
    String path = PATH + "?tenantId=" + UUID.randomUUID();
    assertThat(request(path, null, null).statusCode()).isEqualTo(401);
    String ordinary = session(false).token();
    assertThat(request(path, ordinary, null).statusCode()).isEqualTo(403);
    String export = EXPORT + "?tenantId=" + UUID.randomUUID();
    assertThat(request(export, null, null).statusCode()).isEqualTo(401);
    assertThat(request(export, ordinary, null).statusCode()).isEqualTo(403);
    Session admin = session(true);
    assertThat(request(path, admin.token(), null).statusCode()).isEqualTo(200);
    revokeAdmin();
    assertThat(request(path, admin.token(), null).statusCode()).isEqualTo(403);
    assertThat(request(export, admin.token(), null).statusCode()).isEqualTo(403);
  }

  @Test
  void returnsSafeTimelineAndPagesAcrossSources() throws Exception {
    Session admin = session(true);
    UUID tenant = UUID.randomUUID(), event = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces(id,name,type) VALUES (?,'Audit fixture','ORGANIZATION')",
        tenant);
    HttpResponse<String> locked =
        request(
            "/admin/tenants/" + tenant + "/lock",
            admin.token(),
            "{\"reason\":\"Audit fixture reason\"}");
    assertThat(locked.statusCode()).isEqualTo(200);
    String correlation = locked.headers().firstValue("X-Correlation-ID").orElseThrow();
    jdbc.update(
        """
        INSERT INTO platform.domain_event_outbox
          (event_id, topic, partition_key, event_type, tenant_id, aggregate_id, correlation_id,
           status, attempts, next_attempt_at, created_at, payload, last_error)
        SELECT ?, 'fixture-topic', 'fixture-partition', 'test.event', tenant_id, tenant_id, correlation_id,
               'FAILED', 2, occurred_at, occurred_at - INTERVAL '1 second',
               '{"marker":"fixture-payload"}', 'fixture-error'
        FROM platform.audit_trail WHERE correlation_id=?
        """,
        event,
        correlation);
    String path = PATH + "?correlationId=" + correlation;
    HttpResponse<String> response = request(path, admin.token(), null);
    JsonNode data = data(response);
    JsonNode action = data.path("items").get(0);
    JsonNode outbox = data.path("items").get(1);
    assertThat(data.path("items").size()).isEqualTo(2);
    assertThat(action.path("kind").asString()).isEqualTo("ACTION");
    assertThat(action.path("correlationId").asString()).isEqualTo(correlation);
    assertThat(action.path("tenantId").asString()).isEqualTo(tenant.toString());
    assertThat(action.path("event").isNull()).isTrue();
    String expectedAction =
        """
        {"source":"PLATFORM_ADMIN","action":"TENANT_LOCKED","targetType":"WORKSPACE",
         "targetId":"%s","reason":"Audit fixture reason","actor":{"id":"%s","email":"%s"},
         "previous":{"status":"ACTIVE"},"next":{"status":"SUSPENDED"}}
        """
            .formatted(tenant, admin.id(), admin.email());
    assertThat(action.path("action")).isEqualTo(json.readTree(expectedAction));
    assertThat(outbox.path("kind").asString()).isEqualTo("EVENT");
    assertThat(outbox.path("id").asString()).isEqualTo(event.toString());
    assertThat(outbox.path("action").isNull()).isTrue();
    String expectedEvent =
        """
        {"eventType":"test.event","aggregateId":"%s","deliveryStatus":"FAILED",
         "attempts":2,"publishedAt":null}
        """
            .formatted(tenant);
    assertThat(outbox.path("event")).isEqualTo(json.readTree(expectedEvent));
    assertThat(response.body())
        .doesNotContain(
            "fixture-payload",
            "fixture-error",
            "\"payload\"",
            "\"lastError\"",
            "\"topic\"",
            "\"partitionKey\"");

    JsonNode first = data(request(path + "&limit=1", admin.token(), null));
    assertThat(first.path("hasMore").asBoolean()).isTrue();
    assertThat(first.path("items").size()).isEqualTo(1);
    assertThat(first.path("items").get(0)).isEqualTo(action);
    String cursor = first.path("nextCursor").asString();
    assertThat(cursor).isNotBlank();
    JsonNode second = data(request(path + "&limit=1&cursor=" + cursor, admin.token(), null));
    assertThat(second.path("items").size()).isEqualTo(1);
    assertThat(second.path("items").get(0)).isEqualTo(outbox);
    assertThat(second.path("hasMore").asBoolean()).isFalse();
    assertThat(second.path("nextCursor").isNull()).isTrue();
    JsonNode byTarget =
        data(
            request(
                PATH + "?targetId=" + tenant.toString().toUpperCase(Locale.ROOT),
                admin.token(),
                null));
    assertThat(byTarget.path("items").get(0)).isEqualTo(action);
    assertCsv(admin, tenant, correlation, action, outbox);
  }

  private void assertCsv(
      Session admin, UUID tenant, String correlation, JsonNode action, JsonNode outbox)
      throws Exception {
    HttpResponse<String> csv =
        request(EXPORT + "?correlationId=" + correlation, admin.token(), null);
    assertThat(csv.statusCode()).isEqualTo(200);
    assertThat(csv.headers().firstValue("Content-Type")).hasValue("text/csv;charset=UTF-8");
    assertThat(csv.headers().firstValue("Content-Disposition"))
        .hasValueSatisfying(
            value ->
                assertThat(value)
                    .matches("attachment; filename=\"audit-trail-[0-9]{8}T[0-9]{6}Z\\.csv\""));
    assertThat(csv.headers().firstValue("Cache-Control")).hasValue("no-store");
    assertThat(csv.body())
        .startsWith(CSV_HEADER + "\r\n")
        .doesNotContain(
            admin.email(),
            "Audit fixture reason",
            "SUSPENDED",
            "ACTIVE",
            "fixture-payload",
            "fixture-error");
    assertThat(csv.body().split("\r\n"))
        .containsExactly(
            CSV_HEADER,
            action.path("occurredAt").asString()
                + ",ACTION,PLATFORM_ADMIN,TENANT_LOCKED,"
                + admin.id()
                + ","
                + tenant
                + ",WORKSPACE,"
                + tenant
                + ","
                + correlation
                + ",",
            outbox.path("occurredAt").asString()
                + ",EVENT,,test.event,,"
                + tenant
                + ",,"
                + tenant
                + ","
                + correlation
                + ",FAILED");
  }

  @Test
  void mapsValidationPointersAndInvalidUuid() throws Exception {
    String token = session(true).token();
    invalid(PATH, token, "/filter");
    invalid(EXPORT, token, "/filter");
    String query = PATH + "?correlationId=it-ref";
    invalid(query + "&cursor=abc", token, "/cursor");
    invalid(query + "&limit=0", token, "/limit");
    invalid(query + "&limit=101", token, "/limit");
    invalid(query + "&from=2026-11-28T01:00:00Z&to=2026-11-28T01:00:00Z", token, "/from");
    invalid(query + "&from=2026-01-01T00:00:00Z&to=2026-11-28T01:00:00Z", token, "/to");
    HttpResponse<String> bad = request(PATH + "?tenantId=abc", token, null);
    assertThat(bad.statusCode()).isEqualTo(400);
    assertThat(json.readTree(bad.body()).path("code").asString()).isEqualTo("INVALID_REQUEST");

    HttpResponse<String> badExport = request(EXPORT + "?tenantId=abc", token, null);
    assertThat(badExport.statusCode()).isEqualTo(400);
    assertThat(json.readTree(badExport.body()).path("code").asString())
        .isEqualTo("INVALID_REQUEST");
    assertThat(badExport.headers().firstValue("Content-Type")).hasValue("application/problem+json");
  }

  private void invalid(String path, String token, String field) throws Exception {
    HttpResponse<String> response = request(path, token, null);
    assertThat(response.statusCode()).isEqualTo(422);
    JsonNode problem = json.readTree(response.body());
    assertThat(problem.path("code").asString()).isEqualTo("VALIDATION_ERROR");
    assertThat(problem.path("errors").get(0).path("field").asString()).isEqualTo(field);
  }

  private JsonNode data(HttpResponse<String> response) {
    assertThat(response.statusCode()).isEqualTo(200);
    return json.readTree(response.body()).path("data");
  }

  private HttpResponse<String> request(String path, String token, String body) throws Exception {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + path))
            .header("X-Correlation-ID", "it-ref");
    if (path.startsWith(EXPORT)) request.header("Accept", "text/csv");
    if (token != null) request.header("Authorization", "Bearer " + token);
    if (body != null)
      request
          .header("Content-Type", "application/json")
          .POST(HttpRequest.BodyPublishers.ofString(body));
    return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  private Session session(boolean admin) throws Exception {
    String email = "audit-test-" + UUID.randomUUID() + "@example.test";
    HttpResponse<String> registered =
        TestAccounts.registerVerified(
            client, port, mail, email, "long-test-password-123", "LEARNING");
    JsonNode account = data(registered);
    String issued = account.path("accessToken").asString();
    if (!admin) return new Session(null, issued, email);
    adminId = UUID.fromString(account.path("user").path("id").asString());
    jdbc.update(
        """
        INSERT INTO identity.memberships(id,account_id,workspace_id,role,status)
        VALUES (?,?,?,'SYSTEM_ADMIN','ACTIVE')
        """,
        UUID.randomUUID(),
        adminId,
        PLATFORM);
    String login =
        """
        {"email":"%s","password":"long-test-password-123"}
        """
            .formatted(email);
    String token = data(request("/auth/login", null, login)).path("accessToken").asString();
    return new Session(adminId, token, email);
  }

  private record Session(UUID id, String token, String email) {}
}
