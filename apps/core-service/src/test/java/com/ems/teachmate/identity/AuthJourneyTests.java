package com.ems.teachmate.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TestcontainersConfiguration;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuthJourneyTests {
  @Value("${local.server.port}")
  int port;

  @Autowired JdbcTemplate jdbc;

  @Autowired ObjectMapper json;

  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void registrationLoginAndMeUseHashedPasswordAndScopedToken() throws Exception {
    var email = "teacher-" + UUID.randomUUID() + "@example.test";
    var password = "long-test-password-123";
    var registration = post("register", body(email.toUpperCase(), password, "TEACHING"));
    assertThat(registration.statusCode()).isEqualTo(201);
    var registered = json.readTree(registration.body());
    assertThat(registered.path("user").path("email").asText()).isEqualTo(email);
    assertThat(registered.path("user").path("memberships").get(0).path("roles").get(0).asText())
        .isEqualTo("TEACHER");
    assertThat(registration.body()).doesNotContain(password).doesNotContain("passwordHash");
    var hash =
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

    var login = post("login", body(email, password, "TEACHING"));
    assertThat(login.statusCode()).isEqualTo(200);
    var token = json.readTree(login.body()).path("accessToken").asText();
    var authorization =
        postAuthenticated(
            "authorization-codes",
            "{\"portal\":\"EDUCATOR\",\"redirectUri\":\"http://localhost:5173/auth/callback\"}",
            token);
    assertThat(authorization.statusCode()).isEqualTo(200);
    var redirectUrl = json.readTree(authorization.body()).path("redirectUrl").asText();
    var code = URI.create(redirectUrl).getQuery().substring("code=".length());
    var exchange =
        post(
            "token",
            "{\"code\":\"" + code + "\",\"redirectUri\":\"http://localhost:5173/auth/callback\"}");
    assertThat(exchange.statusCode()).isEqualTo(200);
    assertThat(
            post(
                    "token",
                    "{\"code\":\""
                        + code
                        + "\",\"redirectUri\":\"http://localhost:5173/auth/callback\"}")
                .statusCode())
        .isEqualTo(401);
    var me = get("me", token);
    assertThat(me.statusCode()).isEqualTo(200);
    assertThat(json.readTree(me.body()).path("email").asText()).isEqualTo(email);
    assertThat(get("me", null).statusCode()).isEqualTo(401);
    var tampered = get("me", token + "tampered");
    assertThat(tampered.statusCode()).isEqualTo(401);
    assertThat(json.readTree(tampered.body()).path("title").asText()).isEqualTo("Chưa xác thực");
    assertThat(json.readTree(tampered.body()).path("detail").asText())
        .contains("access token hợp lệ");
  }

  @Test
  void badCredentialsAndInvalidInputAreRejectedWithoutTreatingPortalAsCredential()
      throws Exception {
    var email = "student-" + UUID.randomUUID() + "@example.test";
    var invalidPassword = post("register", body(email, "short", "LEARNING"));
    assertThat(invalidPassword.statusCode()).isEqualTo(422);
    assertThat(json.readTree(invalidPassword.body()).path("errors").get(0).path("field").asText())
        .isEqualTo("/password");
    var invalidEmail = post("register", body("invalid", "long-test-password-123", "LEARNING"));
    assertThat(invalidEmail.statusCode()).isEqualTo(422);
    assertThat(json.readTree(invalidEmail.body()).path("errors").get(0).path("code").asText())
        .isEqualTo("INVALID_FORMAT");
    assertThat(post("register", body(email, "long-test-password-123", "ADMIN")).statusCode())
        .isEqualTo(400);
    assertThat(post("register", body(email, "long-test-password-123", "LEARNING")).statusCode())
        .isEqualTo(201);
    assertThat(post("register", body(email, "long-test-password-123", "LEARNING")).statusCode())
        .isEqualTo(409);

    var wrongPassword = post("login", body(email, "wrong-password", "LEARNING"));
    var unknownUser = post("login", body("unknown@example.test", "wrong-password", "LEARNING"));
    assertThat(wrongPassword.statusCode()).isEqualTo(401);
    assertThat(unknownUser.statusCode()).isEqualTo(401);
    assertThat(json.readTree(wrongPassword.body()).path("code").asText())
        .isEqualTo("INVALID_CREDENTIALS");
    assertThat(json.readTree(wrongPassword.body()).path("title").asText())
        .isEqualTo("Thông tin đăng nhập không hợp lệ");
    assertThat(json.readTree(unknownUser.body()).path("code").asText())
        .isEqualTo("INVALID_CREDENTIALS");
    var otherPortal = post("login", body(email, "long-test-password-123", "PARENTING"));
    assertThat(otherPortal.statusCode()).isEqualTo(200);
    assertThat(
            json.readTree(otherPortal.body())
                .path("user")
                .path("memberships")
                .get(0)
                .path("roles")
                .get(0)
                .asText())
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

  private HttpResponse<String> post(String endpoint, String body) throws Exception {
    var request =
        HttpRequest.newBuilder(uri(endpoint))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
    return client.send(request, HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> get(String endpoint, String token) throws Exception {
    var builder = HttpRequest.newBuilder(uri(endpoint)).GET();
    if (token != null) builder.header("Authorization", "Bearer " + token);
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> postAuthenticated(String endpoint, String body, String token)
      throws Exception {
    var request =
        HttpRequest.newBuilder(uri(endpoint))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer " + token)
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
    return client.send(request, HttpResponse.BodyHandlers.ofString());
  }

  private URI uri(String endpoint) {
    return URI.create("http://localhost:" + port + "/api/v1/auth/" + endpoint);
  }
}
