package com.ems.teachmate.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.identity.application.port.out.PlatformAdminStore;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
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
class PlatformAdministrationTests {
  @Value("${local.server.port}")
  int port;

  @Autowired RecordingAccountMailer accountMail;
  @Autowired JdbcTemplate jdbc;
  @Autowired PlatformAdminStore directory;
  @Autowired DataSource dataSource;
  @Autowired ObjectMapper json;
  @Autowired JwtEncoder jwtEncoder;
  @Autowired com.ems.teachmate.identity.application.port.out.RbacStore rbac;
  private final HttpClient client = HttpClient.newHttpClient();
  private final UUID platform = UUID.fromString("00000000-0000-4000-8000-000000000001");
  private final List<UUID> admins = new ArrayList<>();

  @org.junit.jupiter.api.AfterEach
  void cleanupAdmins() {
    for (UUID id : admins)
      jdbc.update(
          "UPDATE identity.memberships SET status='LEFT' WHERE account_id=? AND workspace_id=?",
          id,
          platform);
  }

  private record Session(UUID id, String token, String cookie, String email) {}

  private Session session(boolean admin) throws Exception {
    String email = "platform-test-" + UUID.randomUUID() + "@example.test";
    HttpResponse<String> registered =
        TestAccounts.registerVerified(
            client, port, accountMail, email, "long-test-password-123", "LEARNING");
    String issued = json.readTree(registered.body()).path("data").path("accessToken").asString();
    UUID id = subject(issued);
    if (admin) {
      jdbc.update(
          "INSERT INTO identity.memberships(id,account_id,workspace_id,role,status) VALUES (?,?,?,'SYSTEM_ADMIN','ACTIVE')",
          UUID.randomUUID(),
          id,
          platform);
      admins.add(id);
    }
    String token =
        sign(
            issued,
            id,
            admin ? List.of("SYSTEM_ADMIN") : List.of("STUDENT"),
            List.of("SYSTEM_MANAGE"),
            List.of());
    return new Session(
        id,
        token,
        registered.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0],
        email);
  }

  private String sign(
      String issued,
      UUID id,
      List<String> roles,
      List<String> permissions,
      List<String> memberships) {
    JsonNode claims = json.readTree(Base64.getUrlDecoder().decode(issued.split("\\.")[1]));
    Instant now = Instant.now();
    return jwtEncoder
        .encode(
            JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder()
                    .issuer("teachmate")
                    .subject(id.toString())
                    .issuedAt(now)
                    .expiresAt(now.plusSeconds(600))
                    .claim("sid", claims.path("sid").asString())
                    .claim("roles", roles)
                    .claim("permissions", permissions)
                    .claim("memberships", memberships)
                    .build()))
        .getTokenValue();
  }

  private HttpResponse<String> request(
      String method, String path, String body, String token, UUID tenant) throws Exception {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + path))
            .header("Authorization", "Bearer " + token)
            .header("X-Correlation-ID", "tm109-integration");
    if (tenant != null) builder.header("X-Tenant-Id", tenant.toString());
    if (body != null) builder.header("Content-Type", "application/json");
    return client.send(
        builder
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> change(String kind, UUID id, boolean lock, String token)
      throws Exception {
    return request(
        "POST",
        "/admin/" + kind + "/" + id + (lock ? "/lock" : "/unlock"),
        "{\"reason\":\"  Xử lý sự cố  \"}",
        token,
        null);
  }

  private int count() {
    return jdbc.queryForObject(
        "SELECT count(*) FROM identity.platform_admin_actions", Integer.class);
  }

  private UUID subject(String token) {
    return UUID.fromString(
        json.readTree(Base64.getUrlDecoder().decode(token.split("\\.")[1])).path("sub").asString());
  }

  @Test
  void lockAccountRevokesAccessAndRefreshAndAuditIsAppendOnly() throws Exception {
    Session admin = session(true), target = session(false);
    HttpResponse<String> search =
        request("GET", "/admin/accounts?q=platform-test", null, admin.token(), null);
    assertThat(search.statusCode()).isEqualTo(200);
    assertThat(search.body())
        .doesNotContain("passwordHash", "googleSubject", "avatarMediaId", "refreshToken");
    assertThat(change("accounts", target.id(), true, admin.token()).statusCode()).isEqualTo(200);
    assertThat(request("GET", "/auth/me", null, target.token(), null).statusCode()).isEqualTo(401);
    HttpResponse<String> refresh =
        client.send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/refresh"))
                .header("Cookie", target.cookie())
                .POST(HttpRequest.BodyPublishers.noBody())
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(refresh.statusCode()).isEqualTo(401);
    assertThat(
            jdbc.queryForObject(
                "SELECT reason FROM identity.platform_admin_actions WHERE target_account_id=?",
                String.class,
                target.id()))
        .isEqualTo("Xử lý sự cố");
    assertThat(
            jdbc.queryForObject(
                "SELECT actor_account_id FROM identity.platform_admin_actions WHERE target_account_id=?",
                UUID.class,
                target.id()))
        .isEqualTo(admin.id());
    assertThat(
            jdbc.queryForObject(
                "SELECT correlation_id FROM identity.platform_admin_actions WHERE target_account_id=?",
                String.class,
                target.id()))
        .matches("tm109-integration\\.[0-9a-f-]{36}");
    int before = count();
    JsonNode scope =
        json.readTree(
                request(
                        "GET",
                        "/admin/accounts/" + target.id() + "/scope",
                        null,
                        admin.token(),
                        null)
                    .body())
            .path("data");
    assertThat(scope.path("latestAction").path("reason").asString()).isEqualTo("Xử lý sự cố");
    assertThat(count()).isEqualTo(before);
    assertThat(change("accounts", target.id(), true, admin.token()).statusCode()).isEqualTo(409);
    assertThat(count()).isEqualTo(before);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE identity.platform_admin_actions SET reason='changed' WHERE target_account_id=?",
                    target.id()))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "DELETE FROM identity.platform_admin_actions WHERE target_account_id=?",
                    target.id()))
        .isInstanceOf(DataAccessException.class);
    assertThat(change("accounts", target.id(), false, admin.token()).statusCode()).isEqualTo(200);
    HttpResponse<String> login =
        TestAccounts.post(
            client,
            port,
            "login",
            json.writeValueAsString(
                Map.of("email", target.email(), "password", "long-test-password-123")));
    assertThat(login.statusCode()).isEqualTo(200);
    assertThat(request("GET", "/auth/me", null, target.token(), null).statusCode()).isEqualTo(401);
    HttpResponse<String> actions =
        request(
            "GET",
            "/admin/actions?accountId=" + target.id() + "&limit=1",
            null,
            admin.token(),
            null);
    assertThat(actions.statusCode()).isEqualTo(200);
    JsonNode page = json.readTree(actions.body()).path("data");
    assertThat(page.path("hasMore").asBoolean()).isTrue();
    HttpResponse<String> next =
        request(
            "GET",
            "/admin/actions?accountId="
                + target.id()
                + "&limit=1&cursor="
                + page.path("nextCursor").asString(),
            null,
            admin.token(),
            null);
    assertThat(next.statusCode()).isEqualTo(200);
    assertThat(
            json.readTree(next.body())
                .path("data")
                .path("items")
                .get(0)
                .path("actionType")
                .asString())
        .isEqualTo("ACCOUNT_LOCKED");
  }

  @Test
  void forgedClaimsAndTenantRolesCannotAccessAnyAdminEndpoint() throws Exception {
    Session target = session(false);
    int before = count();
    List<String> paths =
        List.of(
            "/admin/accounts?q=ab",
            "/admin/tenants?type=ACCOUNT",
            "/admin/accounts/" + target.id() + "/scope",
            "/admin/tenants/" + platform + "/scope",
            "/admin/actions",
            "/admin/accounts/" + target.id() + "/lock",
            "/admin/accounts/" + target.id() + "/unlock",
            "/admin/tenants/" + platform + "/lock",
            "/admin/tenants/" + platform + "/unlock");
    for (String role : List.of("SYSTEM_ADMIN", "ORG_OWNER", "ORG_MANAGER", "TEACHER")) {
      String token =
          sign(target.token(), target.id(), List.of(role), List.of("SYSTEM_MANAGE"), List.of());
      for (String path : paths) {
        boolean write = path.endsWith("/lock") || path.endsWith("/unlock");
        assertThat(
                request(
                        write ? "POST" : "GET",
                        path,
                        write ? "{\"reason\":\"Lý do\"}" : null,
                        token,
                        null)
                    .statusCode())
            .as(role + " " + path)
            .isEqualTo(403);
      }
    }
    assertThat(count()).isEqualTo(before);
  }

  @Test
  void revokedMembershipAndDenyOverrideTakeEffectWithoutNewToken() throws Exception {
    Session admin = session(true);
    assertThat(request("GET", "/admin/actions", null, admin.token(), null).statusCode())
        .isEqualTo(200);
    jdbc.update(
        "UPDATE identity.memberships SET status='SUSPENDED' WHERE account_id=? AND workspace_id=?",
        admin.id(),
        platform);
    assertThat(request("GET", "/admin/actions", null, admin.token(), null).statusCode())
        .isEqualTo(403);
    jdbc.update(
        "UPDATE identity.memberships SET status='ACTIVE' WHERE account_id=? AND workspace_id=?",
        admin.id(),
        platform);
    jdbc.update(
        "INSERT INTO identity.account_permission_overrides(account_id,workspace_id,permission_code,effect) VALUES (?,?,'SYSTEM_MANAGE','DENY')",
        admin.id(),
        platform);
    assertThat(request("GET", "/admin/actions", null, admin.token(), null).statusCode())
        .isEqualTo(403);
  }

  @Test
  void tenantLockSuppressesRoleAndGrantPermissionsAndUnblocksAfterUnlock() throws Exception {
    Session admin = session(true), member = session(false);
    UUID workspace = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces(id,name,type) VALUES (?,'Tenant TM109','ORGANIZATION')",
        workspace);
    jdbc.update(
        "INSERT INTO identity.memberships(id,account_id,workspace_id,role,status) VALUES (?,?,?,'ORG_OWNER','ACTIVE')",
        UUID.randomUUID(),
        member.id(),
        workspace);
    jdbc.update(
        "INSERT INTO identity.account_permission_overrides(account_id,workspace_id,permission_code,effect) VALUES (?,?,'SYSTEM_MANAGE','GRANT')",
        member.id(),
        workspace);
    String token =
        sign(
            member.token(),
            member.id(),
            List.of("ORG_OWNER"),
            List.of("MEMBER_READ"),
            List.of(workspace.toString()));
    assertThat(
            request("GET", "/organizations/current/members", null, token, workspace).statusCode())
        .isEqualTo(200);
    assertThat(rbac.hasEffectivePermission(member.id(), workspace, "SYSTEM_MANAGE")).isTrue();
    assertThat(change("tenants", workspace, true, admin.token()).statusCode()).isEqualTo(200);
    assertThat(
            request("GET", "/organizations/current/members", null, token, workspace).statusCode())
        .isEqualTo(403);
    assertThat(rbac.hasEffectivePermission(member.id(), workspace, "SYSTEM_MANAGE")).isFalse();
    assertThat(rbac.findEffectiveByAccountId(member.id())).doesNotContainKey(workspace);
    assertThat(change("tenants", workspace, false, admin.token()).statusCode()).isEqualTo(200);
    assertThat(
            request("GET", "/organizations/current/members", null, token, workspace).statusCode())
        .isEqualTo(200);
    assertThat(rbac.hasEffectivePermission(member.id(), workspace, "SYSTEM_MANAGE")).isTrue();
    HttpResponse<String> search =
        request("GET", "/admin/tenants?type=ORGANIZATION", null, admin.token(), null);
    assertThat(search.statusCode()).isEqualTo(200);
    assertThat(search.body()).doesNotContain("passwordHash", "googleSubject");
    assertThat(
            request("GET", "/admin/tenants/" + workspace + "/scope", null, admin.token(), null)
                .statusCode())
        .isEqualTo(200);
  }

  @Test
  void rejectsPlatformAndAccountTenantAndSelfLockAndInvalidReasons() throws Exception {
    Session admin = session(true);
    UUID accountWorkspace =
        jdbc.queryForObject(
            "SELECT workspace_id FROM identity.memberships WHERE account_id=? AND role='STUDENT'",
            UUID.class,
            admin.id());
    int before = count();
    for (UUID id : List.of(platform, accountWorkspace))
      for (boolean lock : List.of(true, false)) {
        HttpResponse<String> result = change("tenants", id, lock, admin.token());
        assertThat(result.statusCode()).isEqualTo(422);
        assertThat(result.body()).contains("TENANT_LOCK_NOT_ALLOWED");
      }
    HttpResponse<String> selfLock = change("accounts", admin.id(), true, admin.token());
    assertThat(selfLock.statusCode()).isEqualTo(409);
    assertThat(selfLock.body()).contains("ADMIN_SELF_LOCK_FORBIDDEN");
    for (String reason : List.of(" ", "x".repeat(501)))
      assertThat(
              request(
                      "POST",
                      "/admin/accounts/" + UUID.randomUUID() + "/lock",
                      json.writeValueAsString(Map.of("reason", reason)),
                      admin.token(),
                      null)
                  .statusCode())
          .isEqualTo(422);
    assertThat(
            request(
                    "POST",
                    "/admin/accounts/" + UUID.randomUUID() + "/lock",
                    "{",
                    admin.token(),
                    null)
                .statusCode())
        .isEqualTo(400);
    assertThat(request("GET", "/admin/actions?cursor=bad", null, admin.token(), null).statusCode())
        .isEqualTo(422);
    assertThat(request("GET", "/admin/accounts", null, admin.token(), null).statusCode())
        .isEqualTo(422);
    assertThat(request("GET", "/admin/accounts?q=%25_", null, admin.token(), null).statusCode())
        .isEqualTo(200);
    assertThat(count()).isEqualTo(before);
  }

  @Test
  void directoryValidationLiteralSearchAndNotFoundResponses() throws Exception {
    Session admin = session(true);
    UUID missing = UUID.randomUUID();
    for (String path :
        List.of("/admin/accounts/" + missing + "/scope", "/admin/tenants/" + missing + "/scope")) {
      HttpResponse<String> response = request("GET", path, null, admin.token(), null);
      assertThat(response.statusCode()).isEqualTo(404);
      assertThat(response.body()).contains("ADMIN_TARGET_NOT_FOUND");
    }
    assertThat(change("accounts", missing, true, admin.token()).statusCode()).isEqualTo(404);
    assertThat(change("tenants", missing, true, admin.token()).statusCode()).isEqualTo(404);
    assertThat(
            request("GET", "/admin/tenants?type=ACCOUNT&limit=51", null, admin.token(), null)
                .statusCode())
        .isEqualTo(422);
    assertThat(
            request("GET", "/admin/tenants?type=UNKNOWN", null, admin.token(), null).statusCode())
        .isEqualTo(400);
    for (String path :
        List.of("/admin/accounts?q=%25_", "/admin/tenants?q=%25_", "/admin/accounts?q=%5C%5C")) {
      HttpResponse<String> response = request("GET", path, null, admin.token(), null);
      assertThat(response.statusCode()).isEqualTo(200);
      assertThat(json.readTree(response.body()).path("data").size()).isZero();
    }
    assertThat(
            request("GET", "/admin/tenants?type=PLATFORM", null, admin.token(), null).statusCode())
        .isEqualTo(200);
    assertThat(
            request("GET", "/admin/tenants?type=ACCOUNT", null, admin.token(), null).statusCode())
        .isEqualTo(200);
  }

  @Test
  void personalTenantCanLockAndReadScopeWithoutAuditAndDatabaseRejectsProtectedTypes()
      throws Exception {
    Session admin = session(true);
    UUID workspace = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces(id,name,type) VALUES (?,'Personal TM109','PERSONAL')",
        workspace);
    assertThat(change("tenants", workspace, true, admin.token()).statusCode()).isEqualTo(200);
    int before = count();
    HttpResponse<String> response =
        request("GET", "/admin/tenants/" + workspace + "/scope", null, admin.token(), null);
    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode scope = json.readTree(response.body()).path("data");
    assertThat(scope.path("latestAction").path("actionType").asString()).isEqualTo("TENANT_LOCKED");
    assertThat(scope.path("latestAction").path("actor").path("id").asString())
        .isEqualTo(admin.id().toString());
    assertThat(scope.path("owners").size()).isZero();
    assertThat(count()).isEqualTo(before);
    assertThat(change("tenants", workspace, true, admin.token()).statusCode()).isEqualTo(409);
    assertThat(change("tenants", workspace, false, admin.token()).statusCode()).isEqualTo(200);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE organization.workspaces SET status='SUSPENDED' WHERE id=?", platform))
        .isInstanceOf(DataAccessException.class);
    UUID accountWorkspace =
        jdbc.queryForObject(
            "SELECT workspace_id FROM identity.memberships WHERE account_id=? AND role='STUDENT'",
            UUID.class,
            admin.id());
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE organization.workspaces SET status='SUSPENDED' WHERE id=?",
                    accountWorkspace))
        .isInstanceOf(DataAccessException.class);
  }

  @Test
  void refreshWaitsForAccountBeforeLockingToken() throws Exception {
    Session target = session(false);
    try (ExecutorService pool = Executors.newSingleThreadExecutor();
        Connection connection = dataSource.getConnection()) {
      connection.setAutoCommit(false);
      Future<HttpResponse<String>> refresh;
      try {
        int blockerPid;
        try (PreparedStatement statement = connection.prepareStatement("SELECT pg_backend_pid()");
            ResultSet result = statement.executeQuery()) {
          result.next();
          blockerPid = result.getInt(1);
        }
        try (PreparedStatement statement =
            connection.prepareStatement("SELECT id FROM identity.accounts WHERE id=? FOR UPDATE")) {
          statement.setObject(1, target.id());
          statement.executeQuery().close();
        }
        refresh =
            pool.submit(
                () ->
                    client.send(
                        HttpRequest.newBuilder(
                                URI.create("http://localhost:" + port + "/api/v1/auth/refresh"))
                            .header("Cookie", target.cookie())
                            .timeout(java.time.Duration.ofSeconds(15))
                            .POST(HttpRequest.BodyPublishers.noBody())
                            .build(),
                        HttpResponse.BodyHandlers.ofString()));
        boolean waitingOnAccount = false;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline && !waitingOnAccount) {
          waitingOnAccount =
              Boolean.TRUE.equals(
                  jdbc.queryForObject(
                      "SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE ? = ANY(pg_blocking_pids(pid)) AND query LIKE '%identity.accounts%' AND query LIKE '%FOR SHARE%')",
                      Boolean.class, blockerPid));
          if (!waitingOnAccount) Thread.sleep(20);
        }
        assertThat(waitingOnAccount)
            .as("refresh waits on account before acquiring token lock")
            .isTrue();
        // Revocation must not wait for the refresh token: the old token-first order deadlocks here.
        try (PreparedStatement statement =
            connection.prepareStatement("SET LOCAL lock_timeout = '2s'")) {
          statement.execute();
        }
        try (PreparedStatement statement =
            connection.prepareStatement(
                "UPDATE identity.accounts SET status='SUSPENDED' WHERE id=?")) {
          statement.setObject(1, target.id());
          statement.executeUpdate();
        }
        try (PreparedStatement statement =
            connection.prepareStatement(
                "UPDATE identity.refresh_tokens SET revoked_at=now() WHERE account_id=? AND revoked_at IS NULL")) {
          statement.setObject(1, target.id());
          assertThat(statement.executeUpdate()).isPositive();
        }
        connection.commit();
      } finally {
        connection.rollback();
      }
      assertThat(refresh.get(15, TimeUnit.SECONDS).statusCode()).isEqualTo(401);
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM identity.refresh_tokens WHERE account_id=? AND revoked_at IS NULL",
                  Integer.class,
                  target.id()))
          .isZero();
    }
  }

  @Test
  void concurrentMutualLocksLeaveOneActiveAdmin() throws Exception {
    Session first = session(true), second = session(true);
    CountDownLatch start = new CountDownLatch(1);
    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      Future<Integer> a =
          pool.submit(
              () -> {
                start.await();
                return change("accounts", second.id(), true, first.token()).statusCode();
              });
      Future<Integer> b =
          pool.submit(
              () -> {
                start.await();
                return change("accounts", first.id(), true, second.token()).statusCode();
              });
      start.countDown();
      List<Integer> statuses = List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS));
      assertThat(statuses).contains(200);
      assertThat(statuses).allMatch(s -> s == 200 || s == 401 || s == 403 || s == 409);
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM identity.accounts WHERE id IN (?,?) AND status='ACTIVE'",
                  Integer.class,
                  first.id(),
                  second.id()))
          .isEqualTo(1);
    }
  }

  @Test
  void readsActorEmailsForActiveAndSuspendedAccountsAndOmitsUnknownIds() throws Exception {
    Session active = session(false);
    Session suspended = session(false);
    jdbc.update("UPDATE identity.accounts SET status='SUSPENDED' WHERE id=?", suspended.id());
    assertThat(directory.accountEmails(List.of(active.id(), suspended.id(), UUID.randomUUID())))
        .isEqualTo(Map.of(active.id(), active.email(), suspended.id(), suspended.email()));
  }
}
