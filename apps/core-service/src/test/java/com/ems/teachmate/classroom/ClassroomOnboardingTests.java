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
    var registration = registerTeacher(email);
    assertThat(registration.statusCode()).isEqualTo(201);
    var session = json.readTree(registration.body()).path("data");
    var token = session.path("accessToken").asString();
    var workspace = session.path("user").path("memberships").get(0);
    var workspaceId = workspace.path("workspaceId").asString();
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
            "{\"name\":\"Toán 12A1\",\"subject\":\"Toán học\",\"gradeLevel\":\"Lớp 12\"}",
            token,
            workspaceId);
    assertThat(created.statusCode()).isEqualTo(201);
    var classroom = json.readTree(created.body()).path("data");
    assertThat(classroom.path("name").asString()).isEqualTo("Toán 12A1");
    assertThat(classroom.path("workspaceId").asString()).isEqualTo(workspaceId);
    assertThat(classroom.path("joinCode").asString()).matches("[A-Z2-9]{8}");
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM classroom.classrooms WHERE workspace_id = ?::uuid",
                Integer.class,
                workspaceId))
        .isEqualTo(1);

    var listed = get("/api/v1/classrooms", token, workspaceId);
    assertThat(listed.statusCode()).isEqualTo(200);
    assertThat(listed.body()).contains("Toán 12A1", classroom.path("joinCode").asString());
    var outboxEvent =
        jdbc.queryForMap(
            """
            SELECT event_type, tenant_id, aggregate_id, status, payload
            FROM platform.domain_event_outbox WHERE aggregate_id = ?::uuid
            """,
            classroom.path("id").asString());
    assertThat(outboxEvent.get("event_type")).isEqualTo("classroom.created");
    assertThat(outboxEvent.get("tenant_id").toString()).isEqualTo(workspaceId);
    assertThat(outboxEvent.get("aggregate_id").toString())
        .isEqualTo(classroom.path("id").asString());
    assertThat(outboxEvent.get("status")).isEqualTo("PENDING");
    assertThat(outboxEvent.get("payload").toString())
        .contains(workspaceId, classroom.path("id").asString());
  }

  @Test
  void rejectsCrossTenantHeadersAndHidesDirectObjectReferences() throws Exception {
    var first = session(registerTeacher("tenant-a-" + UUID.randomUUID() + "@example.test"));
    var second = session(registerTeacher("tenant-b-" + UUID.randomUUID() + "@example.test"));
    var created =
        post(
            "/api/v1/classrooms",
            "{\"name\":\"Lớp tenant A\",\"subject\":\"Vật lý\"}",
            first.token(),
            first.tenantId());
    var classroomId = json.readTree(created.body()).path("data").path("id").asString();

    var missingTenantHeader = get("/api/v1/classrooms", first.token(), null);
    assertThat(missingTenantHeader.statusCode()).isEqualTo(400);
    assertThat(json.readTree(missingTenantHeader.body()).path("code").asString())
        .isEqualTo("TENANT_CONTEXT_REQUIRED");

    var forgedTenantHeader = get("/api/v1/classrooms", first.token(), second.tenantId());
    assertThat(forgedTenantHeader.statusCode()).isEqualTo(403);
    assertThat(json.readTree(forgedTenantHeader.body()).path("code").asString())
        .isEqualTo("CROSS_TENANT_ACCESS_DENIED");

    var directObjectReference =
        get("/api/v1/classrooms/" + classroomId, second.token(), second.tenantId());
    assertThat(directObjectReference.statusCode()).isEqualTo(404);
    assertThat(directObjectReference.body()).doesNotContain("Lớp tenant A", first.tenantId());
  }

  @Test
  void teacherCanEditArchiveAndCloneClassWithinTenantBoundary() throws Exception {
    var teacher = session(registerTeacher("lifecycle-" + UUID.randomUUID() + "@example.test"));
    var created =
        post(
            "/api/v1/classrooms",
            "{\"name\":\"Toán 12A1\",\"subject\":\"Toán học\",\"gradeLevel\":\"Lớp 12\"}",
            teacher.token(),
            teacher.tenantId());
    var original = json.readTree(created.body()).path("data");
    var classroomId = original.path("id").asString();
    var originalJoinCode = original.path("joinCode").asString();

    var updated =
        patch(
            "/api/v1/classrooms/" + classroomId,
            "{\"name\":\"Toán nâng cao 12A1\",\"subject\":\"Toán học\",\"gradeLevel\":\"Lớp 12\"}",
            teacher.token(),
            teacher.tenantId());
    assertThat(updated.statusCode()).isEqualTo(200);
    assertThat(updated.body()).contains("Toán nâng cao 12A1");

    var archived =
        post(
            "/api/v1/classrooms/" + classroomId + "/archive",
            "",
            teacher.token(),
            teacher.tenantId());
    assertThat(archived.statusCode()).isEqualTo(200);
    assertThat(json.readTree(archived.body()).path("data").path("status").asString())
        .isEqualTo("ARCHIVED");

    var rejectedEdit =
        patch(
            "/api/v1/classrooms/" + classroomId,
            "{\"name\":\"Không được sửa\",\"subject\":\"Toán học\"}",
            teacher.token(),
            teacher.tenantId());
    assertThat(rejectedEdit.statusCode()).isEqualTo(409);
    assertThat(json.readTree(rejectedEdit.body()).path("code").asString())
        .isEqualTo("CLASSROOM_ARCHIVED");

    var cloned =
        post(
            "/api/v1/classrooms/" + classroomId + "/clone",
            "{\"name\":\"Toán 12A2\"}",
            teacher.token(),
            teacher.tenantId());
    assertThat(cloned.statusCode()).isEqualTo(201);
    var clone = json.readTree(cloned.body()).path("data");
    assertThat(clone.path("id").asString()).isNotEqualTo(classroomId);
    assertThat(clone.path("joinCode").asString()).isNotEqualTo(originalJoinCode);
    assertThat(clone.path("status").asString()).isEqualTo("ACTIVE");
    assertThat(clone.path("name").asString()).isEqualTo("Toán 12A2");
  }

  private HttpResponse<String> registerTeacher(String email) throws Exception {
    return post(
        "/api/v1/auth/register",
        "{\"email\":\""
            + email
            + "\",\"password\":\"long-test-password-123\",\"intent\":\"TEACHING\"}",
        null,
        null);
  }

  private Session session(HttpResponse<String> response) throws Exception {
    var body = json.readTree(response.body()).path("data");
    return new Session(
        body.path("accessToken").asString(),
        body.path("user").path("memberships").get(0).path("workspaceId").asString());
  }

  private HttpResponse<String> post(String path, String body, String token, String tenantId)
      throws Exception {
    var builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .POST(HttpRequest.BodyPublishers.ofString(body));
    if (token != null) builder.header("Authorization", "Bearer " + token);
    if (tenantId != null) builder.header("X-Tenant-Id", tenantId);
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> get(String path, String token, String tenantId) throws Exception {
    var builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + token)
            .GET();
    if (tenantId != null) builder.header("X-Tenant-Id", tenantId);
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> patch(String path, String body, String token, String tenantId)
      throws Exception {
    var builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + token)
            .header("Content-Type", "application/json")
            .header("X-Tenant-Id", tenantId)
            .method("PATCH", HttpRequest.BodyPublishers.ofString(body));
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private record Session(String token, String tenantId) {}
}
