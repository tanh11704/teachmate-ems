package com.ems.teachmate.identity;

import static com.ems.teachmate.support.OpenApiResponses.assertMatches;
import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.Builder;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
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
class AuthJourneyTests {
  @Value("${local.server.port}")
  int port;

  @Autowired RecordingAccountMailer accountMail;

  @Autowired JdbcTemplate jdbc;

  @Autowired ObjectMapper json;

  @Autowired JwtEncoder jwtEncoder;

  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void learningRegistrationCreatesStudentAccountContextNotPersonalWorkspace() throws Exception {
    assertAccountContext("LEARNING", "Hồ sơ học sinh", "STUDENT", "CLASSROOM_JOIN", 5174);
  }

  @Test
  void parentingRegistrationCreatesParentAccountContext() throws Exception {
    assertAccountContext("PARENTING", "Hồ sơ phụ huynh", "PARENT", "CHILD_PROGRESS_READ", 5175);
  }

  private void assertAccountContext(
      String intent, String name, String role, String permission, int portalPort) throws Exception {
    HttpResponse<String> registration =
        registerVerified(
            body(
                "context-" + UUID.randomUUID() + "@example.test",
                "long-test-password-123",
                intent));
    assertThat(registration.statusCode()).isEqualTo(200);
    JsonNode data = json.readTree(registration.body()).path("data");
    JsonNode membership = data.path("user").path("memberships").get(0);
    assertThat(membership.path("workspaceType").asString()).isEqualTo("ACCOUNT");
    assertThat(membership.path("workspaceName").asString()).isEqualTo(name);
    assertThat(membership.path("roles").toString()).isEqualTo("[\"" + role + "\"]");
    assertThat(membership.path("permissions").toString()).contains(permission);
    assertThat(
            jdbc.queryForObject(
                "SELECT type FROM organization.workspaces WHERE id = ?::uuid",
                String.class,
                membership.path("workspaceId").asString()))
        .isEqualTo("ACCOUNT");
    HttpResponse<String> authorization =
        postAuthenticated(
            "authorization-codes",
            json.writeValueAsString(
                Map.of(
                    "portal",
                    role,
                    "redirectUri",
                    "http://localhost:" + portalPort + "/auth/callback")),
            data.path("accessToken").asString());
    assertThat(authorization.statusCode()).isEqualTo(200);
  }

  @Test
  void registrationLoginAndMeUseHashedPasswordAndScopedToken() throws Exception {
    String email = "teacher-" + UUID.randomUUID() + "@example.test";
    String password = "long-test-password-123";
    HttpResponse<String> registration =
        registerVerified(body(email.toUpperCase(), password, "TEACHING"));
    assertThat(registration.statusCode()).isEqualTo(200);
    JsonNode registered = json.readTree(registration.body()).path("data");
    assertThat(registered.path("user").path("email").asString()).isEqualTo(email);
    assertThat(registered.path("user").path("memberships").get(0).path("roles").get(0).asString())
        .isEqualTo("TEACHER");
    assertThat(registered.path("user").path("memberships").get(0).path("permissions").toString())
        .contains("CLASSROOM_MANAGE");
    assertThat(registration.body()).doesNotContain(password).doesNotContain("passwordHash");
    String hash =
        jdbc.queryForObject(
            "SELECT password_hash FROM identity.accounts WHERE email = ?", String.class, email);
    assertThat(hash).startsWith("$2").isNotEqualTo(password);
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM identity.accounts WHERE email = ?", String.class, email))
        .isEqualTo("ACTIVE");
    assertThat(
            jdbc.queryForObject(
                "SELECT w.name FROM organization.workspaces w "
                    + "JOIN identity.memberships m ON m.workspace_id = w.id "
                    + "JOIN identity.accounts a ON a.id = m.account_id WHERE a.email = ?",
                String.class,
                email))
        .isEqualTo("Không gian cá nhân");

    HttpResponse<String> login = post("login", body(email, password, "TEACHING"));
    assertMatches("login", 200, login);
    String token = json.readTree(login.body()).path("data").path("accessToken").asString();
    HttpResponse<String> authorization =
        postAuthenticated(
            "authorization-codes",
            "{\"portal\":\"EDUCATOR\",\"redirectUri\":\"http://localhost:5173/auth/callback\"}",
            token);
    assertMatches("createAuthorizationCode", 200, authorization);
    String redirectUrl =
        json.readTree(authorization.body()).path("data").path("redirectUrl").asString();
    String code = URI.create(redirectUrl).getQuery().substring("code=".length());
    HttpResponse<String> exchange =
        post(
            "token",
            "{\"code\":\"" + code + "\",\"redirectUri\":\"http://localhost:5173/auth/callback\"}");
    assertMatches("exchangeAuthorizationCode", 200, exchange);
    assertThat(
            post(
                    "token",
                    "{\"code\":\""
                        + code
                        + "\",\"redirectUri\":\"http://localhost:5173/auth/callback\"}")
                .statusCode())
        .isEqualTo(401);
    HttpResponse<String> me = get("me", token);
    assertMatches("getCurrentUser", 200, me);
    assertThat(json.readTree(me.body()).path("data").path("email").asString()).isEqualTo(email);
    assertThat(get("me", null).statusCode()).isEqualTo(401);
    HttpResponse<String> tampered = get("me", token + "tampered");
    assertMatches("getCurrentUser", 401, tampered);
    assertThat(json.readTree(tampered.body()).path("title").asString()).isEqualTo("Chưa xác thực");
    assertThat(json.readTree(tampered.body()).path("detail").asString())
        .contains("access token hợp lệ");
  }

  @Test
  void authenticatedTokenWithoutRequiredPermissionReceivesVietnameseForbiddenProblem()
      throws Exception {
    String token = signedToken(List.of(), List.of());

    HttpResponse<String> response = get("me", token);
    assertThat(response.statusCode()).isEqualTo(403);
    assertThat(json.readTree(response.body()).path("code").asString()).isEqualTo("ACCESS_DENIED");
    assertThat(json.readTree(response.body()).path("title").asString())
        .isEqualTo("Không có quyền truy cập");
  }

  @Test
  void refreshTokenIsHttpOnlyRotatedAndReuseRevokesTheWholeFamily() throws Exception {
    String email = "refresh-" + UUID.randomUUID() + "@example.test";
    HttpResponse<String> login =
        registerVerified(body(email, "long-test-password-123", "LEARNING"));
    String firstCookie = cookie(login);
    assertThat(login.headers().firstValue("Set-Cookie").orElseThrow())
        .contains("HttpOnly", "SameSite=Strict", "Path=/api/v1/auth");
    assertThat(login.body()).doesNotContain("refreshToken", firstCookie);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM identity.refresh_tokens WHERE account_id = ?",
                Integer.class,
                UUID.fromString(
                    json.readTree(login.body()).path("data").path("user").path("id").asString())))
        .isEqualTo(1);

    HttpResponse<String> refreshed = postWithCookie("refresh", firstCookie);
    assertMatches("refreshSession", 200, refreshed);
    String rotatedCookie = cookie(refreshed);
    assertThat(rotatedCookie).isNotEqualTo(firstCookie);

    jdbc.update(
        "UPDATE identity.refresh_tokens SET used_at = used_at - INTERVAL '1 minute' WHERE used_at IS NOT NULL");
    assertThat(postWithCookie("refresh", firstCookie).statusCode()).isEqualTo(401);
    assertThat(postWithCookie("refresh", rotatedCookie).statusCode()).isEqualTo(401);

    HttpResponse<String> freshLogin =
        post("login", body(email, "long-test-password-123", "LEARNING"));
    String logoutCookie = cookie(freshLogin);
    HttpResponse<String> logout = postWithCookie("logout", logoutCookie);
    assertMatches("logout", 204, logout);
    assertThat(logout.headers().firstValue("Set-Cookie").orElseThrow()).contains("Max-Age=0");
    assertThat(postWithCookie("refresh", logoutCookie).statusCode()).isEqualTo(401);
  }

  @Test
  void concurrentRefreshWithinGraceWindowDoesNotRevokeTheSharedSession() throws Exception {
    HttpResponse<String> registration =
        registerVerified(
            body(
                "concurrent-" + UUID.randomUUID() + "@example.test",
                "long-test-password-123",
                "LEARNING"));
    String sharedCookie = cookie(registration);

    HttpResponse<String> winner = postWithCookie("refresh", sharedCookie);
    assertThat(winner.statusCode()).isEqualTo(200);
    HttpResponse<String> loser = postWithCookie("refresh", sharedCookie);
    assertMatches("refreshSession", 409, loser);
    assertThat(json.readTree(loser.body()).path("code").asString())
        .isEqualTo("REFRESH_TOKEN_CONCURRENTLY_USED");
    assertThat(loser.headers().firstValue("Set-Cookie")).isEmpty();

    String winnerAccessToken =
        json.readTree(winner.body()).path("data").path("accessToken").asString();
    assertThat(get("me", winnerAccessToken).statusCode()).isEqualTo(200);
    assertThat(postWithCookie("refresh", cookie(winner)).statusCode()).isEqualTo(200);
  }

  @Test
  void logoutRevokesAccessTokensOfThatSessionOnly() throws Exception {
    String email = "logout-access-" + UUID.randomUUID() + "@example.test";
    HttpResponse<String> first =
        registerVerified(body(email, "long-test-password-123", "LEARNING"));
    HttpResponse<String> second = post("login", body(email, "long-test-password-123", "LEARNING"));
    String firstAccessToken =
        json.readTree(first.body()).path("data").path("accessToken").asString();
    String secondAccessToken =
        json.readTree(second.body()).path("data").path("accessToken").asString();
    assertThat(get("me", firstAccessToken).statusCode()).isEqualTo(200);

    assertThat(postWithCookie("logout", cookie(first)).statusCode()).isEqualTo(204);

    HttpResponse<String> revoked = get("me", firstAccessToken);
    assertThat(revoked.statusCode()).isEqualTo(401);
    assertThat(revoked.headers().firstValue("Content-Type").orElseThrow())
        .contains("application/problem+json");
    assertThat(get("me", secondAccessToken).statusCode()).isEqualTo(200);
  }

  @Test
  void accessTokenWithoutSessionClaimIsRejected() throws Exception {
    HttpResponse<String> registration =
        registerVerified(
            body(
                "no-sid-" + UUID.randomUUID() + "@example.test",
                "long-test-password-123",
                "LEARNING"));
    UUID accountId =
        UUID.fromString(
            json.readTree(registration.body()).path("data").path("user").path("id").asString());
    Instant now = Instant.now();
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer("teachmate")
            .subject(accountId.toString())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(60))
            .claim("permissions", List.of("ACCOUNT_READ"))
            .build();
    assertThat(get("me", encode(claims)).statusCode()).isEqualTo(401);
  }

  @Test
  void anotherAllowedPortalCanRefreshTheSharedApiCookie() throws Exception {
    HttpResponse<String> registration =
        registerVerified(
            body(
                "shared-" + UUID.randomUUID() + "@example.test",
                "long-test-password-123",
                "LEARNING"));
    for (String origin : List.of("http://localhost:5173", "http://localhost:5174")) {
      HttpRequest request =
          HttpRequest.newBuilder(uri("refresh"))
              .header("Origin", origin)
              .header("Cookie", cookie(registration))
              .POST(HttpRequest.BodyPublishers.noBody())
              .build();
      HttpResponse<String> refreshed = client.send(request, HttpResponse.BodyHandlers.ofString());
      assertThat(refreshed.statusCode()).isEqualTo(200);
      assertThat(refreshed.headers().firstValue("Access-Control-Allow-Origin")).contains(origin);
      assertThat(refreshed.headers().firstValue("Access-Control-Allow-Credentials"))
          .contains("true");
      registration = refreshed;
    }
  }

  @Test
  void expiredAccessTokenCanBeReplacedUsingOnlyTheRefreshCookie() throws Exception {
    HttpResponse<String> registration =
        registerVerified(
            body(
                "expired-access-" + UUID.randomUUID() + "@example.test",
                "long-test-password-123",
                "LEARNING"));
    String accountId =
        json.readTree(registration.body()).path("data").path("user").path("id").asString();
    Instant now = Instant.now();
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer("teachmate")
            .subject(accountId)
            .issuedAt(now.minusSeconds(300))
            .expiresAt(now.minusSeconds(120))
            .claim("permissions", List.of("ACCOUNT_READ"))
            .build();
    String expiredAccessToken =
        jwtEncoder
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
    assertThat(get("me", expiredAccessToken).statusCode()).isEqualTo(401);

    HttpResponse<String> refreshed = postWithCookie("refresh", cookie(registration));
    assertThat(refreshed.statusCode()).isEqualTo(200);
    String accessToken =
        json.readTree(refreshed.body()).path("data").path("accessToken").asString();
    assertThat(accessToken).isNotBlank().isNotEqualTo(expiredAccessToken);
    assertThat(get("me", accessToken).statusCode()).isEqualTo(200);
  }

  @Test
  void accountLockedAfterSessionIssuanceCannotRefresh() throws Exception {
    for (String status : List.of("SUSPENDED", "DISABLED")) {
      HttpResponse<String> registration =
          registerVerified(
              body(
                  "locked-" + UUID.randomUUID() + "@example.test",
                  "long-test-password-123",
                  "LEARNING"));
      assertThat(registration.statusCode()).isEqualTo(200);
      UUID accountId =
          UUID.fromString(
              json.readTree(registration.body()).path("data").path("user").path("id").asString());
      String accessToken =
          json.readTree(registration.body()).path("data").path("accessToken").asString();
      jdbc.update("UPDATE identity.accounts SET status = ? WHERE id = ?", status, accountId);

      assertThat(get("me", accessToken).statusCode()).isEqualTo(401);
      HttpResponse<String> response = postWithCookie("refresh", cookie(registration));
      assertThat(response.statusCode()).isEqualTo(401);
      assertThat(response.headers().firstValue("Content-Type").orElseThrow())
          .contains("application/problem+json");
      assertThat(json.readTree(response.body()).path("code").asString())
          .isEqualTo("INVALID_REFRESH_TOKEN");
      assertThat(json.readTree(response.body()).path("correlationId").asString()).isNotBlank();
      assertThat(response.headers().firstValue("Set-Cookie").orElseThrow()).contains("Max-Age=0");
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM identity.refresh_tokens WHERE account_id = ? AND revoked_at IS NULL",
                  Integer.class,
                  accountId))
          .isZero();

      jdbc.update("UPDATE identity.accounts SET status = 'ACTIVE' WHERE id = ?", accountId);
      assertThat(postWithCookie("refresh", cookie(registration)).statusCode()).isEqualTo(401);
    }
  }

  @Test
  void missingForgedAndExpiredRefreshCookiesAreRejected() throws Exception {
    HttpResponse<String> missing = post("refresh", "");
    assertThat(missing.statusCode()).isEqualTo(401);
    assertThat(missing.headers().firstValue("Content-Type").orElseThrow())
        .contains("application/problem+json");
    assertThat(json.readTree(missing.body()).path("code").asString())
        .isEqualTo("INVALID_REFRESH_TOKEN");
    assertThat(json.readTree(missing.body()).path("correlationId").asString()).isNotBlank();
    assertThat(postWithCookie("refresh", "teachmate_refresh=forged-test-token").statusCode())
        .isEqualTo(401);

    HttpResponse<String> registration =
        registerVerified(
            body(
                "expired-" + UUID.randomUUID() + "@example.test",
                "long-test-password-123",
                "LEARNING"));
    UUID accountId =
        UUID.fromString(
            json.readTree(registration.body()).path("data").path("user").path("id").asString());
    jdbc.update(
        "UPDATE identity.refresh_tokens SET expires_at = created_at WHERE account_id = ?",
        accountId);
    assertThat(postWithCookie("refresh", cookie(registration)).statusCode()).isEqualTo(401);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM identity.refresh_tokens WHERE account_id = ? AND revoked_at IS NULL",
                Integer.class,
                accountId))
        .isZero();
  }

  @Test
  void systemAdministratorCanEditRoleAndAccountPermissionsStoredInDatabase() throws Exception {
    String email = "parent-rbac-" + UUID.randomUUID() + "@example.test";
    String password = "long-test-password-123";
    HttpResponse<String> registration = registerVerified(body(email, password, "PARENTING"));
    JsonNode registered = json.readTree(registration.body()).path("data");
    UUID accountId = UUID.fromString(registered.path("user").path("id").asString());
    UUID workspaceId =
        UUID.fromString(
            registered.path("user").path("memberships").get(0).path("workspaceId").asString());
    String parentToken = registered.path("accessToken").asString();
    assertThat(getPath("/api/v1/rbac/permissions", parentToken).statusCode()).isEqualTo(403);

    String adminToken =
        signedToken(List.of("SYSTEM_ADMIN"), List.of("SYSTEM_MANAGE", "ACCOUNT_READ"));
    HttpResponse<String> catalog = getPath("/api/v1/rbac/permissions", adminToken);
    assertThat(catalog.statusCode()).isEqualTo(200);
    assertThat(catalog.body()).contains("SYSTEM_MANAGE", "CLASSROOM_MANAGE");

    HttpResponse<String> accountSearch =
        getPath("/api/v1/rbac/accounts?email=" + email.replace("@", "%40"), adminToken);
    assertThat(accountSearch.statusCode()).isEqualTo(200);
    assertThat(accountSearch.body()).contains(email, accountId.toString(), workspaceId.toString());

    HttpResponse<String> currentReviewer =
        getPath("/api/v1/rbac/roles/REVIEWER/permissions", adminToken);
    LinkedHashSet<String> original = new LinkedHashSet<String>();
    json.readTree(currentReviewer.body())
        .path("data")
        .path("permissions")
        .forEach(value -> original.add(value.asString()));
    LinkedHashSet<String> changed = new LinkedHashSet<>(original);
    changed.add("OWN_PROGRESS_READ");
    try {
      HttpResponse<String> updateRole =
          putPath(
              "/api/v1/rbac/roles/REVIEWER/permissions",
              json.writeValueAsString(Map.of("permissions", changed)),
              adminToken);
      assertThat(updateRole.statusCode()).isEqualTo(200);
      assertThat(
              jdbc.queryForObject(
                  """
                  SELECT COUNT(*) FROM identity.role_permissions
                  WHERE role = 'REVIEWER' AND permission_code = 'OWN_PROGRESS_READ'
                  """,
                  Integer.class))
          .isEqualTo(1);
    } finally {
      putPath(
          "/api/v1/rbac/roles/REVIEWER/permissions",
          json.writeValueAsString(Map.of("permissions", original)),
          adminToken);
    }

    HttpResponse<String> overrides =
        putPath(
            "/api/v1/rbac/accounts/" + accountId + "/workspaces/" + workspaceId + "/overrides",
            "{\"grants\":[\"ASSESSMENT_TAKE\"],\"denies\":[\"CHILD_PROGRESS_READ\"]}",
            adminToken);
    assertThat(overrides.statusCode()).isEqualTo(200);
    assertThat(overrides.body()).contains("ASSESSMENT_TAKE", "CHILD_PROGRESS_READ");

    HttpResponse<String> nextLogin = post("login", body(email, password, "PARENTING"));
    String effective =
        json.readTree(nextLogin.body())
            .path("data")
            .path("user")
            .path("memberships")
            .get(0)
            .path("permissions")
            .toString();
    assertThat(effective).contains("ASSESSMENT_TAKE").doesNotContain("CHILD_PROGRESS_READ");
  }

  @Test
  void badCredentialsAndInvalidInputAreRejectedWithoutTreatingPortalAsCredential()
      throws Exception {
    String email = "student-" + UUID.randomUUID() + "@example.test";
    HttpResponse<String> invalidPassword = post("register", body(email, "short", "LEARNING"));
    assertMatches("register", 422, invalidPassword);
    assertThat(json.readTree(invalidPassword.body()).path("errors").get(0).path("field").asString())
        .isEqualTo("/password");
    HttpResponse<String> invalidEmail =
        post("register", body("invalid", "long-test-password-123", "LEARNING"));
    assertThat(invalidEmail.statusCode()).isEqualTo(422);
    assertThat(json.readTree(invalidEmail.body()).path("errors").get(0).path("code").asString())
        .isEqualTo("INVALID_FORMAT");
    assertThat(post("register", body(email, "long-test-password-123", "ADMIN")).statusCode())
        .isEqualTo(400);
    assertThat(registerVerified(body(email, "long-test-password-123", "LEARNING")).statusCode())
        .isEqualTo(200);
    HttpResponse<String> duplicate =
        post("register", body(email, "long-test-password-123", "LEARNING"));
    assertThat(duplicate.statusCode()).isEqualTo(202);
    assertThat(duplicate.headers().firstValue("Set-Cookie")).isEmpty();

    HttpResponse<String> wrongPassword = post("login", body(email, "wrong-password", "LEARNING"));
    HttpResponse<String> unknownUser =
        post("login", body("unknown@example.test", "wrong-password", "LEARNING"));
    assertMatches("login", 401, wrongPassword);
    assertThat(unknownUser.statusCode()).isEqualTo(401);
    assertThat(json.readTree(wrongPassword.body()).path("code").asString())
        .isEqualTo("INVALID_CREDENTIALS");
    assertThat(json.readTree(wrongPassword.body()).path("title").asString())
        .isEqualTo("Thông tin đăng nhập không hợp lệ");
    assertThat(json.readTree(unknownUser.body()).path("code").asString())
        .isEqualTo("INVALID_CREDENTIALS");
    HttpResponse<String> otherPortal =
        post("login", body(email, "long-test-password-123", "PARENTING"));
    assertThat(otherPortal.statusCode()).isEqualTo(200);
    assertThat(
            json.readTree(otherPortal.body())
                .path("data")
                .path("user")
                .path("memberships")
                .get(0)
                .path("roles")
                .get(0)
                .asString())
        .isEqualTo("STUDENT");
  }

  private String body(String email, String password, String workspace) {
    return "{\"email\":\""
        + email
        + "\",\"password\":\""
        + password
        + "\",\"intent\":\""
        + workspace
        + "\"}";
  }

  private HttpResponse<String> registerVerified(String body) throws Exception {
    JsonNode request = json.readTree(body);
    return TestAccounts.registerVerified(
        client,
        port,
        accountMail,
        request.path("email").asString(),
        request.path("password").asString(),
        request.path("intent").asString());
  }

  private HttpResponse<String> post(String endpoint, String body) throws Exception {
    HttpRequest request =
        HttpRequest.newBuilder(uri(endpoint))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
    return client.send(request, HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> postWithCookie(String endpoint, String cookie) throws Exception {
    HttpRequest request =
        HttpRequest.newBuilder(uri(endpoint))
            .header("Cookie", cookie)
            .POST(HttpRequest.BodyPublishers.noBody())
            .build();
    return client.send(request, HttpResponse.BodyHandlers.ofString());
  }

  private String cookie(HttpResponse<String> response) {
    return response.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
  }

  private HttpResponse<String> get(String endpoint, String token) throws Exception {
    Builder builder = HttpRequest.newBuilder(uri(endpoint)).GET();
    if (token != null) builder.header("Authorization", "Bearer " + token);
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> postAuthenticated(String endpoint, String body, String token)
      throws Exception {
    HttpRequest request =
        HttpRequest.newBuilder(uri(endpoint))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer " + token)
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
    return client.send(request, HttpResponse.BodyHandlers.ofString());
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
        registerVerified(
            body(
                "signed-" + UUID.randomUUID() + "@example.test",
                "long-test-password-123",
                "LEARNING"));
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

  private URI uri(String endpoint) {
    return URI.create("http://localhost:" + port + "/api/v1/auth/" + endpoint);
  }
}
