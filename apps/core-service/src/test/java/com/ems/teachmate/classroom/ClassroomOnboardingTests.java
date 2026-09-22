package com.ems.teachmate.classroom;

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
class ClassroomOnboardingTests {
  @Value("${local.server.port}")
  int port;

  @Autowired ObjectMapper json;

  @Autowired JdbcTemplate jdbc;

  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void teacherCanCreateFirstClassInPersonalWorkspaceWithoutOrganizationOrBilling()
      throws Exception {
    var email = "first-class-" + UUID.randomUUID() + "@example.test";
    var registration =
        post(
            "/api/v1/auth/register",
            "{\"email\":\""
                + email
                + "\",\"password\":\"long-test-password-123\",\"intent\":\"TEACHING\"}",
            null);
    assertThat(registration.statusCode()).isEqualTo(201);
    var session = json.readTree(registration.body());
    var token = session.path("accessToken").asText();
    var workspace = session.path("user").path("memberships").get(0);
    var workspaceId = workspace.path("workspaceId").asText();
    assertThat(workspace.path("roles").toString()).contains("TEACHER");
    assertThat(
            jdbc.queryForObject(
                "SELECT type FROM organization.workspaces WHERE id = ?::uuid",
                String.class,
                workspaceId))
        .isEqualTo("PERSONAL");

    var created =
        post(
            "/api/v1/classrooms",
            "{\"workspaceId\":\""
                + workspaceId
                + "\",\"name\":\"Toán 12A1\",\"subject\":\"Toán học\",\"gradeLevel\":\"Lớp 12\"}",
            token);
    assertThat(created.statusCode()).isEqualTo(201);
    var classroom = json.readTree(created.body());
    assertThat(classroom.path("name").asText()).isEqualTo("Toán 12A1");
    assertThat(classroom.path("workspaceId").asText()).isEqualTo(workspaceId);
    assertThat(classroom.path("joinCode").asText()).matches("[A-Z2-9]{8}");
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM classroom.classrooms WHERE workspace_id = ?::uuid",
                Integer.class,
                workspaceId))
        .isEqualTo(1);

    var listed = get("/api/v1/classrooms?workspaceId=" + workspaceId, token);
    assertThat(listed.statusCode()).isEqualTo(200);
    assertThat(listed.body()).contains("Toán 12A1", classroom.path("joinCode").asText());
  }

  private HttpResponse<String> post(String path, String body, String token) throws Exception {
    var builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .POST(HttpRequest.BodyPublishers.ofString(body));
    if (token != null) builder.header("Authorization", "Bearer " + token);
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> get(String path, String token) throws Exception {
    return client.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + token)
            .GET()
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }
}
