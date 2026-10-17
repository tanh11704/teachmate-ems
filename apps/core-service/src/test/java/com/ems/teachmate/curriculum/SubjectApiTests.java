package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TestcontainersConfiguration;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.Builder;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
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
class SubjectApiTests {
  private static final String SUBJECTS = "/api/v1/curriculum/subjects";
  private static final String MATH_10 =
      "{\"name\":\"Toán\",\"gradeLevel\":\"Lớp 10\",\"framework\":\"GDPT 2018\"}";

  @Value("${local.server.port}")
  int port;

  @Autowired ObjectMapper json;

  @Autowired JdbcTemplate jdbc;

  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void teacherManagesSubjectsAndFindsThemBySubject() throws Exception {
    Account teacher = register("TEACHING");

    HttpResponse<String> created = send("POST", SUBJECTS, MATH_10, teacher, teacher.workspaceId());
    assertThat(created.statusCode()).isEqualTo(201);
    JsonNode subject = json.readTree(created.body()).path("data");
    String subjectId = subject.path("id").asString();
    assertThat(subject.path("workspaceId").asString()).isEqualTo(teacher.workspaceId().toString());
    assertThat(subject.path("status").asString()).isEqualTo("ACTIVE");
    send("POST", SUBJECTS, "{\"name\":\"Vật lí\",\"gradeLevel\":\"Lớp 11\"}", teacher, null);

    JsonNode found =
        json.readTree(send("GET", SUBJECTS + "?q=to%C3%A1n", null, teacher, null).body());
    assertThat(found.path("data")).hasSize(1);
    assertThat(found.path("data").get(0).path("id").asString()).isEqualTo(subjectId);

    HttpResponse<String> updated =
        send(
            "PATCH",
            SUBJECTS + "/" + subjectId,
            "{\"name\":\"Đại số\",\"gradeLevel\":\"Lớp 10\"}",
            teacher,
            null);
    assertThat(updated.statusCode()).isEqualTo(200);
    assertThat(json.readTree(updated.body()).path("data").path("framework").isNull()).isTrue();

    HttpResponse<String> archived =
        send("POST", SUBJECTS + "/" + subjectId + "/archive", null, teacher, null);
    assertThat(json.readTree(archived.body()).path("data").path("status").asString())
        .isEqualTo("ARCHIVED");
    assertThat(
            json.readTree(send("GET", SUBJECTS + "?status=ACTIVE", null, teacher, null).body())
                .path("data"))
        .hasSize(1);
    assertProblem(
        send("PATCH", SUBJECTS + "/" + subjectId, MATH_10, teacher, null),
        409,
        "CURRICULUM_SUBJECT_ARCHIVED");
  }

  @Test
  void rejectsInvalidAndDuplicateSubjectsWithFieldDetails() throws Exception {
    Account teacher = register("TEACHING");

    HttpResponse<String> blank =
        send("POST", SUBJECTS, "{\"name\":\" \",\"gradeLevel\":\"Lớp 10\"}", teacher, null);
    assertProblem(blank, 422, "CURRICULUM_NAME_INVALID");
    assertThat(json.readTree(blank.body()).path("errors").get(0).path("field").asString())
        .isEqualTo("/name");

    assertThat(send("POST", SUBJECTS, MATH_10, teacher, null).statusCode()).isEqualTo(201);
    HttpResponse<String> duplicate =
        send(
            "POST",
            SUBJECTS,
            "{\"name\":\"TOÁN\",\"gradeLevel\":\"lớp 10\",\"framework\":\"gdpt 2018\"}",
            teacher,
            null);
    assertProblem(duplicate, 422, "CURRICULUM_NAME_DUPLICATE");
  }

  @Test
  void subjectsAreIsolatedPerWorkspace() throws Exception {
    Account owner = register("TEACHING");
    Account other = register("TEACHING");
    String subjectId =
        json.readTree(send("POST", SUBJECTS, MATH_10, owner, null).body())
            .path("data")
            .path("id")
            .asString();

    HttpResponse<String> hidden = send("GET", SUBJECTS + "/" + subjectId, null, other, null);
    assertProblem(hidden, 404, "CURRICULUM_NOT_FOUND");
    assertThat(hidden.body()).doesNotContain("Toán");
    assertProblem(
        send("POST", SUBJECTS + "/" + subjectId + "/archive", null, other, null),
        404,
        "CURRICULUM_NOT_FOUND");
    assertThat(json.readTree(send("GET", SUBJECTS, null, other, null).body()).path("data"))
        .isEmpty();
    assertThat(send("GET", SUBJECTS, null, other, owner.workspaceId()).statusCode()).isEqualTo(403);
  }

  @Test
  void studentCanReadButNotManageAndSuspendedTeacherIsRejected() throws Exception {
    Account student = register("LEARNING");
    assertThat(send("GET", SUBJECTS, null, student, null).statusCode()).isEqualTo(200);
    assertThat(send("POST", SUBJECTS, MATH_10, student, null).statusCode()).isEqualTo(403);

    Account owner = register("TEACHING");
    Account coTeacher = register("TEACHING");
    addMembership(coTeacher.accountId(), owner.workspaceId(), "TEACHER");
    coTeacher = login(coTeacher);
    assertThat(send("POST", SUBJECTS, MATH_10, coTeacher, owner.workspaceId()).statusCode())
        .isEqualTo(201);

    jdbc.update(
        "UPDATE identity.memberships SET status = 'SUSPENDED' WHERE account_id = ? AND workspace_id = ?",
        coTeacher.accountId(),
        owner.workspaceId());
    assertThat(send("GET", SUBJECTS, null, coTeacher, owner.workspaceId()).statusCode())
        .isEqualTo(403);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM curriculum.subjects WHERE workspace_id = ?",
                Integer.class,
                owner.workspaceId()))
        .isEqualTo(1);
  }

  private void assertProblem(HttpResponse<String> response, int status, String code)
      throws Exception {
    assertThat(response.statusCode()).isEqualTo(status);
    JsonNode problem = json.readTree(response.body());
    assertThat(problem.path("code").asString()).isEqualTo(code);
    assertThat(problem.path("correlationId").asString()).isNotBlank();
  }

  private Account register(String intent) throws Exception {
    String email = "curriculum-" + UUID.randomUUID() + "@example.test";
    String password = UUID.randomUUID().toString();
    HttpResponse<String> response =
        send(
            "POST",
            "/api/v1/auth/register",
            "{\"email\":\""
                + email
                + "\",\"password\":\""
                + password
                + "\",\"intent\":\""
                + intent
                + "\"}",
            null,
            null);
    assertThat(response.statusCode()).isEqualTo(201);
    JsonNode data = json.readTree(response.body()).path("data");
    return new Account(
        UUID.fromString(data.path("user").path("id").asString()),
        email,
        password,
        data.path("accessToken").asString(),
        UUID.fromString(
            data.path("user").path("memberships").get(0).path("workspaceId").asString()));
  }

  private Account login(Account account) throws Exception {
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
        json.readTree(response.body()).path("data").path("accessToken").asString(),
        account.workspaceId());
  }

  private void addMembership(UUID accountId, UUID workspaceId, String role) {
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

  /** A null tenant defaults to the account's own personal workspace. */
  private HttpResponse<String> send(
      String method, String path, String body, Account account, UUID tenantId) throws Exception {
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
      builder.header(
          "X-Tenant-Id", (tenantId == null ? account.workspaceId() : tenantId).toString());
    }
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private record Account(
      UUID accountId, String email, String password, String accessToken, UUID workspaceId) {}
}
