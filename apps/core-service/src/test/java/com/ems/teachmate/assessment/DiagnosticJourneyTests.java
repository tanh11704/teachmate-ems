package com.ems.teachmate.assessment;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.TestcontainersConfiguration;
import java.net.URI;
import java.net.http.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DiagnosticJourneyTests {
  @Value("${local.server.port}")
  int port;

  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate jdbc;
  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void partialIntegrationReportsUnavailableWithoutInventingEnrollmentOrAssigningDiagnostic()
      throws Exception {
    String email = "diagnostic-student-" + UUID.randomUUID() + "@example.test";
    Session teacher =
        register("diagnostic-teacher-" + UUID.randomUUID() + "@example.test", "TEACHING");
    register(email, "LEARNING");
    UUID studentId =
        jdbc.queryForObject("SELECT id FROM identity.accounts WHERE email = ?", UUID.class, email);
    jdbc.update(
        "INSERT INTO identity.memberships(id, account_id, workspace_id, role, status) VALUES (?, ?, ?, 'STUDENT', 'ACTIVE')",
        UUID.randomUUID(),
        studentId,
        UUID.fromString(teacher.tenantId()));
    HttpResponse<String> classroom =
        send("POST", "/api/v1/classrooms", "{\"name\":\"Lớp Toán\",\"subject\":\"Toán\"}", teacher);
    assertThat(classroom.statusCode()).isEqualTo(201);
    String classroomId = json.readTree(classroom.body()).path("data").path("id").asString();
    HttpResponse<String> context = send("GET", "/api/v1/diagnostics/context", null, teacher);
    assertThat(context.statusCode()).isEqualTo(200);
    JsonNode data = json.readTree(context.body()).path("data");
    assertThat(data.path("assignmentAvailable").asBoolean()).isFalse();
    assertThat(data.path("unavailableReason").asString())
        .isEqualTo("ENROLLMENT_INTEGRATION_PENDING");
    assertThat(data.path("classrooms").get(0).path("id").asString()).isEqualTo(classroomId);
    String payload =
        json.writeValueAsString(
            Map.of(
                "classroomId",
                classroomId,
                "studentEmail",
                email,
                "subject",
                "Toán",
                "concepts",
                List.of("Hàm số"),
                "scopeConfirmed",
                true,
                "questionIds",
                List.of(UUID.randomUUID().toString())));
    HttpResponse<String> unavailable = send("POST", "/api/v1/diagnostics", payload, teacher);
    assertThat(unavailable.statusCode()).isEqualTo(503);
    assertThat(unavailable.headers().firstValue("Content-Type").orElse(""))
        .contains("application/problem+json");
    assertThat(unavailable.body()).contains("ENROLLMENT_INTEGRATION_PENDING", "correlationId");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM assessment.diagnostics WHERE workspace_id = ?",
                Long.class,
                UUID.fromString(teacher.tenantId())))
        .isZero();

    String otherEmail = "diagnostic-other-" + UUID.randomUUID() + "@example.test";
    Session otherTeacher = register(otherEmail, "TEACHING");
    assertThat(send("POST", "/api/v1/diagnostics", payload, otherTeacher).statusCode())
        .isEqualTo(404);
    UUID otherId =
        jdbc.queryForObject(
            "SELECT id FROM identity.accounts WHERE email = ?", UUID.class, otherEmail);
    jdbc.update(
        "INSERT INTO identity.memberships(id, account_id, workspace_id, role, status) VALUES (?, ?, ?, 'TEACHER', 'ACTIVE')",
        UUID.randomUUID(),
        otherId,
        UUID.fromString(teacher.tenantId()));
    HttpResponse<String> login = sendLogin(otherEmail);
    otherTeacher =
        new Session(
            json.readTree(login.body()).path("data").path("accessToken").asString(),
            teacher.tenantId());
    HttpResponse<String> otherContext =
        send("GET", "/api/v1/diagnostics/context", null, otherTeacher);
    assertThat(json.readTree(otherContext.body()).path("data").path("classrooms").size()).isZero();
    assertThat(send("POST", "/api/v1/diagnostics", payload, otherTeacher).statusCode())
        .isEqualTo(404);
    assertThat(
            json.readTree(send("GET", "/api/v1/diagnostics", null, otherTeacher).body())
                .path("data")
                .size())
        .isZero();
    jdbc.update(
        "UPDATE identity.memberships SET status = 'SUSPENDED' WHERE account_id = ? AND workspace_id = ?",
        otherId,
        UUID.fromString(teacher.tenantId()));
    assertThat(send("GET", "/api/v1/diagnostics/context", null, otherTeacher).statusCode())
        .isEqualTo(403);
  }

  private HttpResponse<String> sendLogin(String email) throws Exception {
    return client.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/login"))
            .header("Content-Type", "application/json")
            .POST(
                HttpRequest.BodyPublishers.ofString(
                    json.writeValueAsString(
                        Map.of("email", email, "password", "long-test-password-123"))))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private Session register(String email, String intent) throws Exception {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/register"))
            .header("Content-Type", "application/json")
            .POST(
                HttpRequest.BodyPublishers.ofString(
                    "{\"email\":\""
                        + email
                        + "\",\"password\":\"long-test-password-123\",\"intent\":\""
                        + intent
                        + "\"}"))
            .build();
    HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
    assertThat(response.statusCode()).isEqualTo(201);
    JsonNode data = json.readTree(response.body()).path("data");
    return new Session(
        data.path("accessToken").asString(),
        data.path("user").path("memberships").get(0).path("workspaceId").asString());
  }

  private HttpResponse<String> send(String method, String path, String body, Session session)
      throws Exception {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + session.token())
            .header("X-Tenant-Id", session.tenantId());
    if (body != null) builder.header("Content-Type", "application/json");
    if (method.equals("POST")) builder.header("Idempotency-Key", UUID.randomUUID().toString());
    builder.method(
        method,
        body == null
            ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(body));
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private record Session(String token, String tenantId) {}
}
