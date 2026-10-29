package com.ems.teachmate.identity;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;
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
abstract class AuthHttpTestSupport {
  @Value("${local.server.port}")
  int port;

  @Autowired JdbcTemplate jdbc;
  @Autowired ObjectMapper json;
  @Autowired RecordingAccountMailer mail;
  final HttpClient client = HttpClient.newHttpClient();
  static final String PASSWORD = "long-test-password-123";

  String email() {
    return "verify-" + UUID.randomUUID() + "@example.test";
  }

  HttpResponse<String> post(String endpoint, Map<String, String> body) throws Exception {
    return TestAccounts.post(client, port, endpoint, json.writeValueAsString(body));
  }

  HttpResponse<String> register(String email, String password) throws Exception {
    return post("register", Map.of("email", email, "password", password, "intent", "TEACHING"));
  }

  HttpResponse<String> confirm(String token, String password) throws Exception {
    return post("email-verifications/confirm", Map.of("token", token, "password", password));
  }

  HttpResponse<String> resend(String email) throws Exception {
    return post("email-verifications/resend", Map.of("email", email));
  }

  HttpResponse<String> login(String email, String password) throws Exception {
    return post("login", Map.of("email", email, "password", password));
  }

  HttpResponse<String> verified(String email) throws Exception {
    return TestAccounts.registerVerified(client, port, mail, email, PASSWORD, "TEACHING");
  }

  JsonNode data(HttpResponse<String> response) {
    return json.readTree(response.body()).path("data");
  }

  UUID id(String email) {
    return jdbc.queryForObject("SELECT id FROM identity.accounts WHERE email=?", UUID.class, email);
  }

  int memberships(String email) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM identity.memberships WHERE account_id=?", Integer.class, id(email));
  }

  void releaseCooldown(String email) {
    jdbc.update(
        "UPDATE identity.account_mail_dispatches SET created_at=now()-interval '2 minutes' WHERE account_id=?",
        id(email));
  }

  String cookie(HttpResponse<String> response) {
    return response.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
  }

  HttpResponse<String> refresh(String cookie) throws Exception {
    return client.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/refresh"))
            .header("Cookie", cookie)
            .POST(HttpRequest.BodyPublishers.noBody())
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  HttpResponse<String> me(String accessToken) throws Exception {
    return client.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/me"))
            .header("Authorization", "Bearer " + accessToken)
            .GET()
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }
}
