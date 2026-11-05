package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.Builder;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Real HTTP calls through security and tenant filters, shared by curriculum API tests. */
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class CurriculumApiTestSupport {
  static final String API = "/api/v1/curriculum";

  @Value("${local.server.port}")
  int port;

  @Autowired RecordingAccountMailer accountMail;

  @Autowired ObjectMapper json;

  @Autowired JdbcTemplate jdbc;

  private final HttpClient client = HttpClient.newHttpClient();

  JsonNode data(HttpResponse<String> response) throws Exception {
    return json.readTree(response.body()).path("data");
  }

  void assertProblem(HttpResponse<String> response, int status, String code) throws Exception {
    assertThat(response.statusCode()).isEqualTo(status);
    JsonNode problem = json.readTree(response.body());
    assertThat(problem.path("code").asString()).isEqualTo(code);
    assertThat(problem.path("correlationId").asString()).isNotBlank();
  }

  Account register(String intent) throws Exception {
    String email = "curriculum-" + UUID.randomUUID() + "@example.test";
    String password = UUID.randomUUID().toString();
    HttpResponse<String> response =
        TestAccounts.registerVerified(client, port, accountMail, email, password, intent);
    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode session = data(response);
    return new Account(
        UUID.fromString(session.path("user").path("id").asString()),
        email,
        password,
        session.path("accessToken").asString(),
        UUID.fromString(
            session.path("user").path("memberships").get(0).path("workspaceId").asString()));
  }

  Account login(Account account) throws Exception {
    HttpResponse<String> response =
        send(
            "POST",
            "/api/v1/auth/login",
            "{\"email\":\"" + account.email() + "\",\"password\":\"" + account.password() + "\"}",
            null,
            null);
    assertThat(response.statusCode()).isEqualTo(200);
    return new Account(
        account.accountId(),
        account.email(),
        account.password(),
        data(response).path("accessToken").asString(),
        account.workspaceId());
  }

  void addMembership(UUID accountId, UUID workspaceId, String role) {
    jdbc.update(
        """
        INSERT INTO identity.memberships (id, account_id, workspace_id, role, status, created_at)
        VALUES (?, ?, ?, ?, 'ACTIVE', now())
        """,
        UUID.randomUUID(),
        accountId,
        workspaceId,
        role);
  }

  String createSubject(Account teacher, String name) throws Exception {
    HttpResponse<String> response =
        send(
            "POST",
            API + "/subjects",
            "{\"name\":\"" + name + "\",\"gradeLevel\":\"Lớp 10\"}",
            teacher,
            null);
    assertThat(response.statusCode()).isEqualTo(201);
    return data(response).path("id").asString();
  }

  String createTopic(Account teacher, String subject, String parentId, String name)
      throws Exception {
    HttpResponse<String> response = postTopic(teacher, subject, parentId, name);
    assertThat(response.statusCode()).isEqualTo(201);
    return data(response).path("id").asString();
  }

  HttpResponse<String> postTopic(Account teacher, String subject, String parentId, String name)
      throws Exception {
    String parent = parentId == null ? "null" : "\"" + parentId + "\"";
    return send(
        "POST",
        API + "/subjects/" + subject + "/topics",
        "{\"parentId\":" + parent + ",\"name\":\"" + name + "\"}",
        teacher,
        null);
  }

  /** A null tenant defaults to the account's own personal workspace. */
  HttpResponse<String> send(String method, String path, String body, Account account, UUID tenantId)
      throws Exception {
    return send(method, path, body, account, tenantId, true);
  }

  HttpResponse<String> sendWithoutTenant(String method, String path, Account account)
      throws Exception {
    return send(method, path, null, account, null, false);
  }

  private HttpResponse<String> send(
      String method, String path, String body, Account account, UUID tenantId, boolean withTenant)
      throws Exception {
    Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body));
    if (account != null) {
      builder.header("Authorization", "Bearer " + account.accessToken());
    }
    if (account != null && withTenant) {
      builder.header(
          "X-Tenant-Id", (tenantId == null ? account.workspaceId() : tenantId).toString());
    }
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  record Account(
      UUID accountId, String email, String password, String accessToken, UUID workspaceId) {}
}
