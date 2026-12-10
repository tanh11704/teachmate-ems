package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.media.application.port.out.ObjectStorage;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackPublication;
import com.ems.teachmate.questionbank.application.port.out.QuestionRevisionStore;
import com.ems.teachmate.questionbank.domain.model.CognitiveLevel;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionPack.Publication;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.questionbank.domain.model.QuestionVisibility;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import java.io.ByteArrayInputStream;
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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class QuestionPackApiTests {
  private static final String PATH = "/api/v1/marketplace/question-packs";
  private static final UUID PLATFORM = UUID.fromString("00000000-0000-4000-8000-000000000001");
  private static final String PERMISSION = "QUESTION_PACK_AUTHOR";
  private static final byte[] PNG =
      Base64.getDecoder()
          .decode(
              "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+8UkQAAAAASUVORK5CYII=");
  private final HttpClient http = HttpClient.newHttpClient();

  @Value("${local.server.port}")
  int port;

  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate jdbc;
  @Autowired RecordingAccountMailer mail;
  @Autowired QuestionRevisionStore revisions;
  @Autowired QuestionPackPublication publications;
  @Autowired TransactionTemplate transactions;
  @MockitoBean ObjectStorage objects;

  @Test
  void createsReplaysAuditsAndFreezesWithoutOpeningTheCatalog() throws Exception {
    Session admin = session("SYSTEM_ADMIN", false);
    UUID question =
        question(
            PLATFORM,
            admin.account(),
            QuestionVisibility.PLATFORM,
            QuestionLifecycle.APPROVED,
            "Bản in");
    UUID privateId =
        question(
            PLATFORM,
            admin.account(),
            QuestionVisibility.PRIVATE,
            QuestionLifecycle.READY,
            "Tài liệu riêng");
    HttpResponse<String> picked =
        send("GET", PATH + "/candidates", admin.token(), PLATFORM, null, null);
    assertThat(picked.statusCode()).isEqualTo(200);
    assertThat(picked.body()).contains(question.toString()).doesNotContain(privateId.toString());

    UUID cover = cover(admin);
    String key = UUID.randomUUID().toString();
    String draft = body(cover, question, "Evidence-01");
    HttpResponse<String> created = send("POST", PATH, admin.token(), PLATFORM, draft, key);
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    JsonNode data = data(created);
    UUID pack = UUID.fromString(data.path("id").asString());
    JsonNode declaration = data.path("items").get(0).path("declaration");
    assertThat(declaration.path("status").asString()).isEqualTo("DECLARED");
    assertThat(declaration.path("declaredBy").asString()).isEqualTo(admin.account().toString());
    assertThat(data.path("draftRevision").asInt()).isEqualTo(1);
    assertThat(data(send("POST", PATH, admin.token(), PLATFORM, draft, key)).path("id").asString())
        .isEqualTo(pack.toString());
    problem(
        send("POST", PATH, admin.token(), PLATFORM, body(cover, question, "Other"), key),
        409,
        "IDEMPOTENCY_KEY_REUSED");

    String update = PATH + "/authoring/drafts/" + pack + "?expectedDraftRevision=1";
    HttpResponse<String> invalid =
        send("PUT", update, admin.token(), PLATFORM, body(cover, privateId, "Invalid"), null);
    problem(invalid, 422, "PACK_VALIDATION_ERROR");
    assertThat(json.readTree(invalid.body()).path("errors").get(0).path("code").asString())
        .isEqualTo("PACK_QUESTION_PRIVATE");
    assertThat(
            data(send(
                    "GET", PATH + "/authoring/drafts/" + pack, admin.token(), PLATFORM, null, null))
                .path("draftRevision")
                .asInt())
        .isEqualTo(1);

    Session editor = session("TEACHER", true);
    HttpResponse<String> changed =
        send("PUT", update, editor.token(), PLATFORM, body(cover, question, "Evidence-02"), null);
    assertThat(changed.statusCode()).as(changed.body()).isEqualTo(200);
    assertThat(data(changed).path("updatedBy").asString()).isEqualTo(editor.account().toString());
    assertThat(
            jdbc.queryForList(
                """
        SELECT action, actor_id, evidence_reference, question_version FROM questionbank.question_pack_audit
        WHERE workspace_id=? AND pack_id=? AND question_id IS NOT NULL ORDER BY occurred_at
        """,
                PLATFORM,
                pack))
        .containsExactly(
            Map.of(
                "action",
                "ITEM_ADDED",
                "actor_id",
                admin.account(),
                "evidence_reference",
                "Evidence-01",
                "question_version",
                1),
            Map.of(
                "action",
                "DECLARATION_UPDATED",
                "actor_id",
                editor.account(),
                "evidence_reference",
                "Evidence-02",
                "question_version",
                1));
    assertThat(
            jdbc.queryForList(
                """
        SELECT action, actor_id, draft_revision FROM questionbank.question_pack_audit
        WHERE workspace_id=? AND pack_id=? AND draft_revision IS NOT NULL ORDER BY draft_revision
        """,
                PLATFORM,
                pack))
        .containsExactly(
            Map.of("action", "DRAFT_CREATED", "actor_id", admin.account(), "draft_revision", 1),
            Map.of("action", "DRAFT_UPDATED", "actor_id", editor.account(), "draft_revision", 2));
    problem(
        send("PUT", update, editor.token(), PLATFORM, draft, null),
        409,
        "PACK_DRAFT_REVISION_CONFLICT");

    Publication frozen =
        transactions.execute(status -> publications.freezeReviewedDraft(PLATFORM, pack, 2));
    assertThat(frozen).isNotNull();
    assertThat(frozen.packVersion()).isEqualTo(1);
    assertThat(frozen.snapshot().items().getFirst().provenance().source()).isEqualTo("Bản in");
    assertThat(frozen.snapshot().items().getFirst().declaration().evidenceReference())
        .isEqualTo("Evidence-02");
    Publication replay =
        transactions.execute(status -> publications.freezeReviewedDraft(PLATFORM, pack, 2));
    assertThat(replay).isEqualTo(frozen);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
        UPDATE questionbank.question_pack_versions SET pack_version=2 WHERE workspace_id=? AND pack_id=?
        """,
                    PLATFORM,
                    pack))
        .isInstanceOf(DataAccessException.class);
    problem(
        send(
            "PUT",
            PATH + "/authoring/drafts/" + pack + "?expectedDraftRevision=2",
            editor.token(),
            PLATFORM,
            draft,
            null),
        409,
        "PACK_ALREADY_PUBLISHED");
  }

  @Test
  void requiresCurrentPlatformMembershipAndScopedPermission() throws Exception {
    Session teacher = session("TEACHER", false);
    String draft = body(UUID.randomUUID(), UUID.randomUUID(), "REF");
    String key = UUID.randomUUID().toString();
    problem(send("POST", PATH, teacher.token(), PLATFORM, draft, key), 403, "ACCESS_DENIED");

    Session manager = session("ORG_MANAGER", false);
    problem(send("POST", PATH, manager.token(), PLATFORM, draft, key), 403, "ACCESS_DENIED");
    UUID organization = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces (id, name, type) VALUES (?, 'Test org', 'ORGANIZATION')",
        organization);
    jdbc.update(
        """
        INSERT INTO identity.memberships (id, account_id, workspace_id, role, status)
        VALUES (?, ?, ?, 'ORG_MANAGER', 'ACTIVE')
        """,
        UUID.randomUUID(),
        manager.account(),
        organization);
    grant(manager.account(), organization, "GRANT");
    manager = login(manager);
    problem(send("POST", PATH, manager.token(), organization, draft, key), 403, "ACCESS_DENIED");
    problem(send("POST", PATH, manager.token(), PLATFORM, draft, key), 403, "ACCESS_DENIED");

    Session editor = session("TEACHER", true);
    JsonNode me = data(send("GET", "/api/v1/auth/me", editor.token(), null, null, null));
    assertThat(me.path("memberships").toString()).contains(PERMISSION, "ADMIN");
    HttpResponse<String> authorization =
        send(
            "POST",
            "/api/v1/auth/authorization-codes",
            editor.token(),
            null,
            """
            {"portal":"ADMIN","redirectUri":"http://localhost:5177/auth/callback"}
            """,
            null);
    assertThat(authorization.statusCode()).isEqualTo(200);
    assertThat(
            send("GET", PATH + "/authoring/drafts", editor.token(), PLATFORM, null, null)
                .statusCode())
        .isEqualTo(200);
    jdbc.update(
        """
        UPDATE identity.memberships SET status='SUSPENDED' WHERE account_id=? AND workspace_id=?
        """,
        editor.account(),
        PLATFORM);
    problem(send("POST", PATH, editor.token(), PLATFORM, draft, key), 403, "ACCESS_DENIED");

    Session admin = session("SYSTEM_ADMIN", false);
    grant(admin.account(), PLATFORM, "DENY");
    problem(send("POST", PATH, admin.token(), PLATFORM, draft, key), 403, "ACCESS_DENIED");
  }

  @Test
  void hidesForeignAndPrivatePeerQuestionsAndRestrictsCoverAccess() throws Exception {
    Session admin = session("SYSTEM_ADMIN", false);
    Session peer = session("TEACHER", false);
    UUID foreign =
        question(
            peer.personalWorkspace(),
            peer.account(),
            QuestionVisibility.PLATFORM,
            QuestionLifecycle.APPROVED,
            "Nguồn");
    UUID privateId =
        question(
            PLATFORM, peer.account(), QuestionVisibility.PRIVATE, QuestionLifecycle.READY, "Nguồn");
    for (UUID id : List.of(foreign, privateId, UUID.randomUUID())) {
      problem(
          send(
              "POST",
              PATH,
              admin.token(),
              PLATFORM,
              body(UUID.randomUUID(), id, "REF"),
              UUID.randomUUID().toString()),
          404,
          "PACK_QUESTION_NOT_FOUND");
    }
    UUID cover = cover(admin);
    when(objects.get(anyString()))
        .thenAnswer(
            invocation ->
                new ObjectStorage.StoredObject(
                    new ByteArrayInputStream(PNG), "image/png", PNG.length));
    assertThat(
            send(
                    "GET",
                    PATH + "/cover-images/" + cover + "/content",
                    admin.token(),
                    PLATFORM,
                    null,
                    null)
                .headers()
                .firstValue("Cache-Control"))
        .contains("no-store");
    problem(
        send(
            "GET",
            PATH + "/cover-images/" + cover + "/content",
            peer.token(),
            PLATFORM,
            null,
            null),
        403,
        "ACCESS_DENIED");
    assertThat(
            send("GET", "/api/v1/media/" + cover + "/content", null, null, null, null).statusCode())
        .isEqualTo(403);
  }

  private Session session(String platformRole, boolean allowed) throws Exception {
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
    if (allowed) grant(account, PLATFORM, "GRANT");
    return login(new Session(account, personal, email, password, ""));
  }

  private Session login(Session session) throws Exception {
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

  private void grant(UUID account, UUID workspace, String effect) {
    jdbc.update(
        """
        INSERT INTO identity.account_permission_overrides (account_id, workspace_id, permission_code, effect)
        VALUES (?, ?, ?, ?)
        """,
        account,
        workspace,
        PERMISSION,
        effect);
  }

  private UUID question(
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

  private UUID cover(Session admin) throws Exception {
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
    assertThat(uploaded.statusCode()).as(uploaded.body()).isEqualTo(201);
    UUID id = UUID.fromString(data(uploaded).path("id").asString());
    assertThat(data(http.send(request, HttpResponse.BodyHandlers.ofString())).path("id").asString())
        .isEqualTo(id.toString());
    return id;
  }

  private String body(UUID cover, UUID question, String evidence) {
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

  private HttpResponse<String> send(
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

  private JsonNode data(HttpResponse<String> response) {
    return json.readTree(response.body()).path("data");
  }

  private void problem(HttpResponse<String> response, int status, String code) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
    assertThat(json.readTree(response.body()).path("code").asString()).isEqualTo(code);
  }

  private record Session(
      UUID account, UUID personalWorkspace, String email, String password, String token) {}
}
