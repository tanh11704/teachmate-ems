package com.ems.teachmate.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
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
class AccessControlAuditTests {
  @Value("${local.server.port}")
  int port;

  @Autowired RecordingAccountMailer accountMail;

  @Autowired JdbcTemplate jdbc;

  @Autowired ObjectMapper json;

  @Autowired JwtEncoder jwtEncoder;

  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void roleReplacementHasExactSnapshotsActorAndNoOpSuppression() throws Exception {
    String token = signedToken(List.of("SYSTEM_ADMIN"), List.of("SYSTEM_MANAGE"));
    UUID actor = subject(token);
    String path = "/api/v1/rbac/roles/REVIEWER/permissions";
    LinkedHashSet<String> original = new LinkedHashSet<>();
    json.readTree(getPath(path, token).body())
        .path("data")
        .path("permissions")
        .forEach(v -> original.add(v.asString()));
    LinkedHashSet<String> updated = new LinkedHashSet<>(original);
    if (!updated.add("OWN_PROGRESS_READ")) updated.remove("OWN_PROGRESS_READ");
    int before = count();
    try {
      assertThat(
              putPath(path, json.writeValueAsString(Map.of("permissions", updated)), token)
                  .statusCode())
          .isEqualTo(200);
      assertThat(count()).isEqualTo(before + 1);
      HttpResponse<String> lookup =
          getPath("/api/v1/rbac/audit-events?roleCode=REVIEWER&limit=1", token);
      assertThat(lookup.statusCode()).isEqualTo(200);
      JsonNode event = json.readTree(lookup.body()).path("data").path("items").get(0);
      assertThat(event.path("actorAccountId").asString()).isEqualTo(actor.toString());
      assertThat(event.path("actorEmail").asString()).contains("@example.test");
      assertThat(event.path("changeType").asString()).isEqualTo("ROLE_PERMISSIONS_REPLACED");
      assertThat(event.path("roleCode").asString()).isEqualTo("REVIEWER");
      assertThat(values(event.path("previousValue").path("permissions")))
          .containsExactlyInAnyOrderElementsOf(original);
      assertThat(values(event.path("newValue").path("permissions")))
          .containsExactlyInAnyOrderElementsOf(updated);
      assertThat(Instant.parse(event.path("changedAt").asString()))
          .isBeforeOrEqualTo(Instant.now());
      assertThat(
              putPath(path, json.writeValueAsString(Map.of("permissions", updated)), token)
                  .statusCode())
          .isEqualTo(200);
      assertThat(count()).isEqualTo(before + 1);
    } finally {
      assertThat(
              putPath(path, json.writeValueAsString(Map.of("permissions", original)), token)
                  .statusCode())
          .isEqualTo(200);
    }
  }

  @Test
  void overrideLookupPaginatesNewestFirstAndNeverStoresSecrets() throws Exception {
    String admin = signedToken(List.of("SYSTEM_ADMIN"), List.of("SYSTEM_MANAGE"));
    JsonNode parent = registerParent();
    String account = parent.path("user").path("id").asString();
    String workspace =
        parent.path("user").path("memberships").get(0).path("workspaceId").asString();
    String path = "/api/v1/rbac/accounts/" + account + "/workspaces/" + workspace + "/overrides";
    assertThat(
            putPath(path, "{\"grants\":[\"ASSESSMENT_TAKE\"],\"denies\":[]}", admin).statusCode())
        .isEqualTo(200);
    assertThat(
            putPath(path, "{\"grants\":[],\"denies\":[\"CHILD_PROGRESS_READ\"]}", admin)
                .statusCode())
        .isEqualTo(200);
    String lookup = "/api/v1/rbac/audit-events?accountId=" + account + "&limit=1";
    HttpResponse<String> response = getPath(lookup, admin);
    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode first = json.readTree(response.body()).path("data");
    assertThat(first.path("hasMore").asBoolean()).isTrue();
    assertThat(first.path("items").size()).isEqualTo(1);
    JsonNode event = first.path("items").get(0);
    assertThat(event.path("actorAccountId").asString()).isEqualTo(subject(admin).toString());
    assertThat(event.path("targetAccountId").asString()).isEqualTo(account);
    assertThat(event.path("workspaceId").asString()).isEqualTo(workspace);
    assertThat(event.path("workspaceName").asString()).isEqualTo("Không gian cá nhân");
    assertThat(event.path("targetEmail").asString())
        .isEqualTo(parent.path("user").path("email").asString());
    assertThat(values(event.path("previousValue").path("grants")))
        .containsExactly("ASSESSMENT_TAKE");
    assertThat(values(event.path("newValue").path("denies")))
        .containsExactly("CHILD_PROGRESS_READ");
    JsonNode second =
        json.readTree(
                getPath(lookup + "&cursor=" + first.path("nextCursor").asString(), admin).body())
            .path("data");
    assertThat(second.path("hasMore").asBoolean()).isFalse();
    assertThat(second.path("items").get(0).path("id").asString())
        .isNotEqualTo(event.path("id").asString());
    assertThat(Instant.parse(event.path("changedAt").asString()))
        .isAfterOrEqualTo(Instant.parse(second.path("items").get(0).path("changedAt").asString()));
    String stored =
        String.join(
            "",
            jdbc.queryForList(
                "SELECT coalesce(previous_value::text, '') || new_value::text FROM identity.access_control_changes WHERE target_account_id = ?",
                String.class,
                UUID.fromString(account)));
    assertThat(stored + response.body())
        .doesNotContain(
            "long-test-password-123",
            admin,
            parent.path("accessToken").asString(),
            "password",
            "token");
    UUID id = UUID.fromString(event.path("id").asString());
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE identity.access_control_changes SET changed_at = now() WHERE id = ?",
                    id))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(
            () -> jdbc.update("DELETE FROM identity.access_control_changes WHERE id = ?", id))
        .isInstanceOf(DataAccessException.class);
  }

  @Test
  void deniedAndInvalidRequestsNeverProduceSuccessfulAudit() throws Exception {
    String admin = signedToken(List.of("SYSTEM_ADMIN"), List.of("SYSTEM_MANAGE"));
    JsonNode parent = registerParent();
    String path =
        "/api/v1/rbac/accounts/"
            + parent.path("user").path("id").asString()
            + "/workspaces/"
            + parent.path("user").path("memberships").get(0).path("workspaceId").asString()
            + "/overrides";
    int before = count();
    String parentToken = parent.path("accessToken").asString();
    for (HttpResponse<String> denied :
        List.of(
            getPath("/api/v1/rbac/audit-events", parentToken),
            putPath(path, "{\"grants\":[],\"denies\":[]}", parentToken))) {
      assertThat(denied.statusCode()).isEqualTo(403);
      assertThat(json.readTree(denied.body()).path("code").asString()).isEqualTo("ACCESS_DENIED");
    }
    assertThat(putPath(path, "{\"grants\":[\"SYSTEM_MANAGE\"],\"denies\":[]}", admin).statusCode())
        .isEqualTo(422);
    for (String query : List.of("cursor=invalid", "limit=0", "limit=101", "roleCode=invalid")) {
      HttpResponse<String> invalid = getPath("/api/v1/rbac/audit-events?" + query, admin);
      assertThat(invalid.statusCode()).as(query).isEqualTo(422);
      if (query.startsWith("limit"))
        assertThat(invalid.body()).contains("/limit", "VALIDATION_ERROR");
      if (query.startsWith("roleCode"))
        assertThat(invalid.body()).contains("/roleCode", "VALIDATION_ERROR");
    }
    assertThat(count()).isEqualTo(before);
  }

  @Test
  void membershipHistoryRejectsUpdateAndPreservesExistingCascade() throws Exception {
    JsonNode parent = registerParent();
    UUID account = UUID.fromString(parent.path("user").path("id").asString());
    UUID workspace =
        UUID.fromString(
            parent.path("user").path("memberships").get(0).path("workspaceId").asString());
    UUID membership =
        jdbc.queryForObject(
            "SELECT id FROM identity.memberships WHERE account_id=? AND workspace_id=?",
            UUID.class,
            account,
            workspace);
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
      INSERT INTO organization.membership_changes (id, workspace_id, membership_id, target_account_id, actor_account_id, change_type, previous_role, new_role, previous_status, new_status, reason, changed_at)
      VALUES (?, ?, ?, ?, ?, 'SUSPENDED', 'PARENT', 'PARENT', 'ACTIVE', 'SUSPENDED', 'Kiểm thử audit', now())
      """,
        id,
        workspace,
        membership,
        account,
        account);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE organization.membership_changes SET reason='Khác' WHERE id=?", id))
        .isInstanceOf(DataAccessException.class);
    jdbc.update("DELETE FROM identity.memberships WHERE id=?", membership);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM organization.membership_changes WHERE id=?",
                Integer.class,
                id))
        .isZero();
  }

  @Test
  void auditInsertFailureRollsBackThePermissionMutation() throws Exception {
    String admin = signedToken(List.of("SYSTEM_ADMIN"), List.of("SYSTEM_MANAGE"));
    JsonNode parent = registerParent();
    String account = parent.path("user").path("id").asString();
    String workspace =
        parent.path("user").path("memberships").get(0).path("workspaceId").asString();
    String path = "/api/v1/rbac/accounts/" + account + "/workspaces/" + workspace + "/overrides";
    int before = count();
    // Test-only database fault scoped to this new target account. A failed audit must fail closed.
    jdbc.execute(
        "ALTER TABLE identity.access_control_changes ADD CONSTRAINT test_reject_audit CHECK (target_account_id IS DISTINCT FROM '"
            + UUID.fromString(account)
            + "'::uuid) NOT VALID");
    try {
      assertThat(
              putPath(path, "{\"grants\":[\"ASSESSMENT_TAKE\"],\"denies\":[]}", admin).statusCode())
          .isEqualTo(500);
      assertThat(count()).isEqualTo(before);
      assertThat(json.readTree(getPath(path, admin).body()).path("data").size()).isZero();
    } finally {
      jdbc.execute("ALTER TABLE identity.access_control_changes DROP CONSTRAINT test_reject_audit");
    }
  }

  @Test
  void concurrentReplacementsFormAnAccurateSnapshotChain() throws Exception {
    String admin = signedToken(List.of("SYSTEM_ADMIN"), List.of("SYSTEM_MANAGE"));
    JsonNode parent = registerParent();
    String account = parent.path("user").path("id").asString();
    String workspace =
        parent.path("user").path("memberships").get(0).path("workspaceId").asString();
    String path = "/api/v1/rbac/accounts/" + account + "/workspaces/" + workspace + "/overrides";
    CountDownLatch start = new CountDownLatch(1);
    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      Future<HttpResponse<String>> first =
          executor.submit(
              () -> {
                start.await();
                return putPath(path, "{\"grants\":[\"ASSESSMENT_TAKE\"],\"denies\":[]}", admin);
              });
      Future<HttpResponse<String>> second =
          executor.submit(
              () -> {
                start.await();
                return putPath(path, "{\"grants\":[],\"denies\":[\"CHILD_PROGRESS_READ\"]}", admin);
              });
      start.countDown();
      assertThat(first.get(20, TimeUnit.SECONDS).statusCode()).isEqualTo(200);
      assertThat(second.get(20, TimeUnit.SECONDS).statusCode()).isEqualTo(200);
    }
    JsonNode events =
        json.readTree(getPath("/api/v1/rbac/audit-events?accountId=" + account, admin).body())
            .path("data")
            .path("items");
    assertThat(events.size()).isEqualTo(2);
    assertThat(events.get(0).path("previousValue")).isEqualTo(events.get(1).path("newValue"));
    assertThat(events.get(1).path("previousValue").path("grants").size()).isZero();
    assertThat(events.get(1).path("previousValue").path("denies").size()).isZero();
  }

  @Test
  void cursorUsesUuidToBreakTimestampTiesAndSupportsUnfilteredLookup() throws Exception {
    String admin = signedToken(List.of("SYSTEM_ADMIN"), List.of("SYSTEM_MANAGE"));
    JsonNode parent = registerParent();
    UUID account = UUID.fromString(parent.path("user").path("id").asString());
    UUID workspace =
        UUID.fromString(
            parent.path("user").path("memberships").get(0).path("workspaceId").asString());
    UUID first = UUID.randomUUID();
    UUID second = UUID.randomUUID();
    String insert =
        """
      INSERT INTO identity.access_control_changes (id, actor_account_id, change_type, target_account_id, workspace_id, previous_value, new_value, changed_at)
      VALUES (?, ?, 'ACCOUNT_OVERRIDES_REPLACED', ?, ?, '{"grants":[],"denies":[]}', '{"grants":["ASSESSMENT_TAKE"],"denies":[]}', '2026-10-28T01:00:00Z')
      """;
    for (UUID id : List.of(first, second))
      jdbc.update(insert, id, subject(admin), account, workspace);
    HttpResponse<String> unfiltered = getPath("/api/v1/rbac/audit-events", admin);
    assertThat(unfiltered.statusCode()).isEqualTo(200);
    String path = "/api/v1/rbac/audit-events?accountId=" + account + "&limit=1";
    JsonNode page1 = json.readTree(getPath(path, admin).body()).path("data");
    JsonNode page2 =
        json.readTree(
                getPath(path + "&cursor=" + page1.path("nextCursor").asString(), admin).body())
            .path("data");
    assertThat(page1.path("hasMore").asBoolean()).isTrue();
    assertThat(page2.path("hasMore").asBoolean()).isFalse();
    List<String> expected =
        Stream.of(first.toString(), second.toString()).sorted(Comparator.reverseOrder()).toList();
    assertThat(
            List.of(
                page1.path("items").get(0).path("id").asString(),
                page2.path("items").get(0).path("id").asString()))
        .containsExactlyElementsOf(expected);
  }

  private JsonNode registerParent() throws Exception {
    HttpResponse<String> response =
        TestAccounts.registerVerified(
            client,
            port,
            accountMail,
            "audit-parent-" + UUID.randomUUID() + "@example.test",
            "long-test-password-123",
            "PARENTING");
    assertThat(response.statusCode()).isEqualTo(200);
    return json.readTree(response.body()).path("data");
  }

  private UUID subject(String token) {
    return UUID.fromString(
        json.readTree(Base64.getUrlDecoder().decode(token.split("\\.")[1])).path("sub").asString());
  }

  private List<String> values(JsonNode node) {
    ArrayList<String> result = new ArrayList<>();
    node.forEach(v -> result.add(v.asString()));
    return result;
  }

  private int count() {
    return jdbc.queryForObject(
        "SELECT count(*) FROM identity.access_control_changes", Integer.class);
  }

  private HttpResponse<String> getPath(String path, String token) throws Exception {
    return client.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + token)
            .GET()
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> putPath(String path, String body, String token) throws Exception {
    return client.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + token)
            .header("Content-Type", "application/json")
            .PUT(HttpRequest.BodyPublishers.ofString(body))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  /** Ký token với quyền tùy chỉnh nhưng gắn vào một phiên thật để qua được kiểm tra session. */
  private String signedToken(List<String> roles, List<String> permissions) throws Exception {
    HttpResponse<String> registration =
        TestAccounts.registerVerified(
            client,
            port,
            accountMail,
            "signed-" + UUID.randomUUID() + "@example.test",
            "long-test-password-123",
            "LEARNING");
    String issued = json.readTree(registration.body()).path("data").path("accessToken").asString();
    JsonNode issuedClaims = json.readTree(Base64.getUrlDecoder().decode(issued.split("\\.")[1]));
    Instant now = Instant.now();
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer("teachmate")
            .subject(issuedClaims.path("sub").asString())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(60))
            .claim("sid", issuedClaims.path("sid").asString())
            .claim("roles", roles)
            .claim("permissions", permissions)
            .build();
    return encode(claims);
  }

  private String encode(JwtClaimsSet claims) {
    return jwtEncoder
        .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
        .getTokenValue();
  }
}
