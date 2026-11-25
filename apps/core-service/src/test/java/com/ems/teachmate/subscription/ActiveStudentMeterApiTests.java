package com.ems.teachmate.subscription;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.subscription.application.port.out.ActiveStudentSnapshotStore;
import com.ems.teachmate.subscription.domain.model.ActiveStudentSnapshot;
import com.ems.teachmate.subscription.domain.model.BillingCycle;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ActiveStudentMeterApiTests {
  @Value("${local.server.port}")
  int port;

  @Value("${teachmate.time-zone:Asia/Ho_Chi_Minh}")
  ZoneId zone;

  @Autowired ObjectMapper json;
  @Autowired RecordingAccountMailer mail;
  @Autowired JwtEncoder encoder;
  @Autowired JdbcTemplate jdbc;
  @Autowired Clock clock;
  @Autowired ActiveStudentSnapshotStore store;
  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void requiresSystemPermissionAndReturnsContractErrors() throws Exception {
    String path = path(workspace("PERSONAL"));
    String query = "?from=" + month() + "&to=" + month();
    call("GET", path + query, null, null, 401);
    error(call("GET", path + query, null, session(false), 403), "ACCESS_DENIED");

    Session admin = session(true);
    error(call("GET", path + "?from=2026-1&to=" + month(), null, admin, 400), "INVALID_REQUEST");
    error(call("GET", path + "?from=" + month(), null, admin, 400), "INVALID_REQUEST");
    error(call("GET", path + "/2026-13/students", null, admin, 400), "INVALID_REQUEST");
    error(call("GET", path + "/+12026-01/students", null, admin, 400), "INVALID_REQUEST");
    error(
        call("GET", path + "/" + month().plusMonths(1) + "/students", null, admin, 422),
        "VALIDATION_ERROR");
    for (UUID invalid : List.of(UUID.randomUUID(), workspace("ACCOUNT"))) {
      error(call("GET", path(invalid) + query, null, admin, 422), "SUBSCRIPTION_NOT_APPLICABLE");
    }
  }

  @Test
  void exposesMonthStatesPagesReconciliationAndAppendOnlyRevisions() throws Exception {
    Session admin = session(true);
    UUID workspace = workspace("ORGANIZATION");
    String base = path(workspace);
    YearMonth current = month();
    YearMonth missing = current.minusMonths(1);
    YearMonth closed = current.minusMonths(2);
    UUID a = student("Học sinh A");
    UUID b = student("Học sinh B");
    UUID live = student("Học sinh đối soát");
    store.insertIfAbsent(
        ActiveStudentSnapshot.closedByJob(workspace, closed, Set.of(a, b), clock.instant()));
    enroll(workspace, admin.actor(), live, new BillingCycle(missing).startsAt(zone));

    JsonNode monthResponse =
        call("GET", base + "?from=" + closed + "&to=" + current, null, admin, 200);
    JsonNode months = monthResponse.path("data").path("items");
    assertThat(months).hasSize(3);
    assertThat(months.get(0).path("status").asString()).isEqualTo("CLOSED");
    assertThat(months.get(0).path("revision").asInt()).isEqualTo(1);
    assertThat(months.get(1).path("status").asString()).isEqualTo("MISSING");
    assertThat(months.get(1).get("revision").isNull()).isTrue();
    assertThat(months.get(2).path("status").asString()).isEqualTo("PROVISIONAL");
    assertThat(months.get(2).get("ruleVersion").isNull()).isTrue();
    assertThat(months.get(2).path("studentCount").asInt()).isEqualTo(1);

    JsonNode pageResponse =
        call("GET", base + "/" + closed + "/students?page=1&size=1", null, admin, 200);
    JsonNode page = pageResponse.path("data");
    assertThat(page.path("page").asInt()).isEqualTo(1);
    assertThat(page.path("size").asInt()).isEqualTo(1);
    assertThat(page.path("total").asLong()).isEqualTo(2);
    assertThat(page.path("items")).hasSize(1);
    UUID last = a.compareTo(b) < 0 ? b : a;
    assertThat(page.path("items").get(0).path("studentId").asString()).isEqualTo(last.toString());
    JsonNode defaultPage =
        call("GET", base + "/" + closed + "/students", null, admin, 200).path("data");
    assertThat(defaultPage.path("size").asInt()).isEqualTo(50);
    assertThat(defaultPage.path("page").asInt()).isZero();

    JsonNode reconciliationResponse =
        call("GET", base + "/" + missing + "/reconciliation", null, admin, 200);
    JsonNode comparison = reconciliationResponse.path("data");
    assertThat(comparison.path("latestRevision").asInt()).isZero();
    assertThat(comparison.get("recordedCount").isNull()).isTrue();
    assertThat(comparison.path("recomputedCount").asInt()).isEqualTo(1);
    assertThat(comparison.path("added").get(0).path("studentId").asString())
        .isEqualTo(live.toString());
    assertThat(comparison.path("removed")).isEmpty();

    String revisions = base + "/" + missing + "/revisions";
    error(
        call("POST", revisions, Map.of("reason", "Thiếu revision"), admin, 422),
        "VALIDATION_ERROR");
    error(
        call("POST", revisions, Map.of("expectedRevision", 0, "reason", " "), admin, 422),
        "VALIDATION_ERROR");
    error(
        call(
            "POST",
            revisions,
            Map.of("expectedRevision", 0, "reason", "Đối soát", "actorId", a),
            admin,
            400),
        "INVALID_REQUEST");
    JsonNode revisionResponse = call("POST", revisions, revision(0), admin, 201);
    JsonNode result = revisionResponse.path("data");
    assertThat(result.path("cycle").asString()).isEqualTo(missing.toString());
    assertThat(result.path("revision").asInt()).isEqualTo(1);
    assertThat(store.findLatest(workspace, missing).orElseThrow().createdBy())
        .isEqualTo(admin.actor());
    error(call("POST", revisions, revision(0), admin, 409), "ACTIVE_STUDENT_SNAPSHOT_CONFLICT");
    error(call("POST", revisions, revision(1), admin, 422), "VALIDATION_ERROR");
  }

  private YearMonth month() {
    return BillingCycle.of(clock.instant(), zone).month();
  }

  private static String path(UUID workspace) {
    return "/workspaces/" + workspace + "/active-students";
  }

  private static Map<String, Object> revision(int expected) {
    return Map.of("expectedRevision", expected, "reason", "Đối soát");
  }

  private UUID workspace(String type) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces(id, name, type) VALUES (?, 'TM-107', ?)", id, type);
    return id;
  }

  private UUID student(String name) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO identity.accounts(id, email, display_name) VALUES (?, ?, ?)",
        id,
        id + "@example.test",
        name);
    return id;
  }

  private void enroll(UUID workspace, UUID actor, UUID student, Instant startsAt) {
    UUID classroom = UUID.randomUUID();
    UUID enrollment = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO classroom.classrooms(id, workspace_id, created_by, name, subject, join_code, status)
        VALUES (?, ?, ?, 'TM-107', 'Toán', ?, 'ACTIVE')
        """,
        classroom,
        workspace,
        actor,
        classroom.toString().substring(0, 8));
    jdbc.update(
        """
        INSERT INTO classroom.enrollments(id, workspace_id, classroom_id, student_id, status)
        VALUES (?, ?, ?, ?, 'ACTIVE')
        """,
        enrollment,
        workspace,
        classroom,
        student);
    jdbc.update(
        """
        INSERT INTO classroom.enrollment_periods(id, workspace_id, enrollment_id, started_at)
        VALUES (?, ?, ?, ?)
        """,
        UUID.randomUUID(),
        workspace,
        enrollment,
        startsAt.atOffset(ZoneOffset.UTC));
  }

  private static void error(JsonNode response, String code) {
    assertThat(response.path("code").asString()).isEqualTo(code);
    assertThat(response.path("correlationId").asString()).isNotBlank();
  }

  private JsonNode call(String method, String path, Object body, Session session, int status)
      throws Exception {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/api/v1/subscription" + path))
            .header("Content-Type", "application/json")
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
    if (session != null) request.header("Authorization", "Bearer " + session.token());
    HttpResponse<String> response =
        client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
    return json.readTree(response.body());
  }

  private Session session(boolean admin) throws Exception {
    String issued =
        json.readTree(
                TestAccounts.registerVerified(
                        client,
                        port,
                        mail,
                        "meter-" + UUID.randomUUID() + "@example.test",
                        "long-test-password-123",
                        "LEARNING")
                    .body())
            .path("data")
            .path("accessToken")
            .asString();
    JsonNode claims = json.readTree(Base64.getUrlDecoder().decode(issued.split("\\.")[1]));
    String actor = claims.path("sub").asString();
    Instant now = clock.instant();
    JwtClaimsSet signed =
        JwtClaimsSet.builder()
            .issuer("teachmate")
            .subject(actor)
            .issuedAt(now)
            .expiresAt(now.plusSeconds(600))
            .claim("sid", claims.path("sid").asString())
            .claim("roles", List.of(admin ? "SYSTEM_ADMIN" : "TEACHER"))
            .claim("permissions", admin ? List.of("SYSTEM_MANAGE") : List.of())
            .build();
    return new Session(
        UUID.fromString(actor),
        encoder
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), signed))
            .getTokenValue());
  }

  private record Session(UUID actor, String token) {}
}
