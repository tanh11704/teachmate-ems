package com.ems.teachmate.support;

import static com.ems.teachmate.support.OpenApiResponses.assertMatches;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.media.application.port.out.ObjectStorage;
import com.ems.teachmate.questionbank.application.port.out.QuestionRevisionStore;
import com.ems.teachmate.questionbank.domain.model.CognitiveLevel;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.questionbank.domain.model.QuestionVisibility;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

public abstract class QuestionPackApiFixtures {
  protected static final String PATH = "/api/v1/marketplace/question-packs";
  protected static final UUID PLATFORM = UUID.fromString("00000000-0000-4000-8000-000000000001");
  protected static final byte[] PNG =
      Base64.getDecoder()
          .decode(
              "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+8UkQAAAAASUVORK5CYII=");
  private final HttpClient http = HttpClient.newHttpClient();

  @Value("${local.server.port}")
  int port;

  @Autowired protected ObjectMapper json;
  @Autowired protected JdbcTemplate jdbc;
  @Autowired RecordingAccountMailer mail;
  @Autowired QuestionRevisionStore revisions;
  @MockitoBean protected ObjectStorage objects;

  protected Session session(String platformRole, String permission) throws Exception {
    String email = UUID.randomUUID() + "@example.test";
    String password = UUID.randomUUID().toString();
    JsonNode session =
        data(TestAccounts.registerVerified(http, port, mail, email, password, "TEACHING"));
    UUID account = UUID.fromString(session.path("user").path("id").asString());
    UUID personal =
        UUID.fromString(
            session.path("user").path("memberships").get(0).path("workspaceId").asString());
    jdbc.update(
        """
        INSERT INTO identity.memberships (id, account_id, workspace_id, role, status)
        VALUES (?, ?, ?, ?, 'ACTIVE')
        """,
        UUID.randomUUID(),
        account,
        PLATFORM,
        platformRole);
    if (permission != null) grant(account, PLATFORM, permission, "GRANT");
    return login(new Session(account, personal, email, password, ""));
  }

  protected Session login(Session session) throws Exception {
    HttpResponse<String> response =
        TestAccounts.post(
            http,
            port,
            "login",
            json.writeValueAsString(
                Map.of("email", session.email(), "password", session.password())));
    assertThat(response.statusCode()).isEqualTo(200);
    return new Session(
        session.account(),
        session.personalWorkspace(),
        session.email(),
        session.password(),
        data(response).path("accessToken").asString());
  }

  protected void grant(UUID account, UUID workspace, String permission, String effect) {
    jdbc.update(
        """
        INSERT INTO identity.account_permission_overrides (account_id, workspace_id, permission_code, effect)
        VALUES (?, ?, ?, ?)
        """,
        account,
        workspace,
        permission,
        effect);
  }

  protected UUID question(
      UUID workspace,
      UUID author,
      QuestionVisibility visibility,
      QuestionLifecycle status,
      String source) {
    UUID id = UUID.randomUUID();
    Instant now = Instant.now();
    jdbc.update(
        """
        INSERT INTO questionbank.questions (id, workspace_id, author_id, content, expected_time_seconds,
            cognitive_level, created_at, updated_at, subject, lifecycle, visibility, source, version,
            question_type, grading_guide)
        VALUES (?, ?, ?, 'Tính đạo hàm', 30, 'VAN_DUNG', now(), now(), 'Toán', ?, ?, ?, 1, 'ESSAY', 'Chấm theo bước')
        """,
        id,
        workspace,
        author,
        status.name(),
        visibility.name(),
        source);
    revisions.append(
        new Question(
            id,
            workspace,
            author,
            "Tính đạo hàm",
            QuestionType.ESSAY,
            List.of(),
            null,
            null,
            "Chấm theo bước",
            "Toán",
            30,
            CognitiveLevel.VAN_DUNG,
            status,
            visibility,
            source,
            null,
            null,
            null,
            null,
            null,
            1,
            List.of(),
            List.of(),
            now,
            now),
        Map.of());
    return id;
  }

  protected UUID cover(Session admin) throws Exception {
    String key = UUID.randomUUID().toString();
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    body.write(
        ("--fixture\r\nContent-Disposition: form-data; name=\"file\"; filename=\"cover.png\""
                + "\r\nContent-Type: image/png\r\n\r\n")
            .getBytes(StandardCharsets.UTF_8));
    body.write(PNG);
    body.write("\r\n--fixture--\r\n".getBytes(StandardCharsets.UTF_8));
    HttpRequest request =
        HttpRequest.newBuilder(uri(PATH + "/cover-images"))
            .header("Authorization", "Bearer " + admin.token())
            .header("X-Tenant-Id", PLATFORM.toString())
            .header("Idempotency-Key", key)
            .header("Content-Type", "multipart/form-data; boundary=fixture")
            .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
            .build();
    HttpResponse<String> uploaded = http.send(request, HttpResponse.BodyHandlers.ofString());
    assertMatches("uploadQuestionPackCover", 201, uploaded);
    UUID id = UUID.fromString(data(uploaded).path("id").asString());
    assertThat(data(http.send(request, HttpResponse.BodyHandlers.ofString())).path("id").asString())
        .isEqualTo(id.toString());
    return id;
  }

  protected String body(UUID cover, UUID question, String evidence) {
    return json.writeValueAsString(
        Map.of(
            "title",
            "Gói đạo hàm",
            "subject",
            "Toán",
            "coverage",
            "Khối 12",
            "terms",
            "Dùng trong lớp",
            "coverMediaId",
            cover,
            "items",
            List.of(
                Map.of(
                    "questionId",
                    question,
                    "version",
                    1,
                    "rightsBasis",
                    "PLATFORM_AUTHORED",
                    "evidenceReference",
                    evidence,
                    "declaredBy",
                    UUID.randomUUID(),
                    "status",
                    "VERIFIED"))));
  }

  protected HttpResponse<String> send(
      String method, String path, String token, UUID workspace, String body, String key)
      throws Exception {
    HttpRequest.Builder request = HttpRequest.newBuilder(uri(path));
    if (token != null) request.header("Authorization", "Bearer " + token);
    if (workspace != null) request.header("X-Tenant-Id", workspace.toString());
    if (key != null) request.header("Idempotency-Key", key);
    if (body != null) request.header("Content-Type", "application/json");
    return http.send(
        request
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private URI uri(String path) {
    return URI.create("http://localhost:" + port + path);
  }

  protected JsonNode data(HttpResponse<String> response) {
    return json.readTree(response.body()).path("data");
  }

  protected void problem(HttpResponse<String> response, int status, String code) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
    assertThat(json.readTree(response.body()).path("code").asString()).isEqualTo(code);
  }

  protected record Session(
      UUID account, UUID personalWorkspace, String email, String password, String token) {}
}
