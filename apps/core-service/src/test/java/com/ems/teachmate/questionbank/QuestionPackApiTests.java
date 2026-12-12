package com.ems.teachmate.questionbank;

import static com.ems.teachmate.support.OpenApiResponses.assertMatches;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.media.application.port.out.ObjectStorage;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackPublication;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionPack.Publication;
import com.ems.teachmate.questionbank.domain.model.QuestionVisibility;
import com.ems.teachmate.support.QuestionPackApiFixtures;
import java.io.ByteArrayInputStream;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class QuestionPackApiTests extends QuestionPackApiFixtures {
  private static final String PERMISSION = "QUESTION_PACK_AUTHOR";

  @Autowired QuestionPackPublication publications;
  @Autowired TransactionTemplate transactions;

  @Test
  void createsReplaysAuditsAndFreezesWithoutOpeningTheCatalog() throws Exception {
    Session admin = session("SYSTEM_ADMIN", null);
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
    assertMatches("listQuestionPackCandidates", 200, picked);
    assertThat(picked.body()).contains(question.toString()).doesNotContain(privateId.toString());

    UUID cover = cover(admin);
    String key = UUID.randomUUID().toString();
    String draft = body(cover, question, "Evidence-01");
    HttpResponse<String> created = send("POST", PATH, admin.token(), PLATFORM, draft, key);
    assertMatches("createQuestionPack", 201, created);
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
    HttpResponse<String> savedDraft =
        send("GET", PATH + "/authoring/drafts/" + pack, admin.token(), PLATFORM, null, null);
    assertMatches("getQuestionPackDraft", 200, savedDraft);
    assertThat(data(savedDraft).path("draftRevision").asInt()).isEqualTo(1);

    Session editor = session("TEACHER", PERMISSION);
    HttpResponse<String> changed =
        send("PUT", update, editor.token(), PLATFORM, body(cover, question, "Evidence-02"), null);
    assertMatches("replaceQuestionPackDraft", 200, changed);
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

    String submit =
        PATH + "/authoring/drafts/" + pack + "/review-submissions?expectedDraftRevision=2";
    HttpResponse<String> submitted = send("POST", submit, editor.token(), PLATFORM, null, null);
    assertMatches("submitQuestionPackForReview", 200, submitted);
    assertThat(data(submitted).path("status").asString()).isEqualTo("REVIEW");
    assertThat(data(submitted).path("draftRevision").asInt()).isEqualTo(2);
    UUID reviewer = admin.account();
    Publication frozen =
        transactions.execute(
            status -> publications.freezeReviewedDraft(PLATFORM, pack, 2, reviewer));
    assertThat(frozen).isNotNull();
    assertThat(frozen.packVersion()).isEqualTo(1);
    assertThat(frozen.snapshot().items().getFirst().provenance().source()).isEqualTo("Bản in");
    assertThat(frozen.snapshot().items().getFirst().declaration().evidenceReference())
        .isEqualTo("Evidence-02");
    assertThat(frozen.snapshot().items().getFirst().declaration().verifiedBy()).isEqualTo(reviewer);
    Publication replay =
        transactions.execute(
            status -> publications.freezeReviewedDraft(PLATFORM, pack, 2, reviewer));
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
    Session teacher = session("TEACHER", null);
    String draft = body(UUID.randomUUID(), UUID.randomUUID(), "REF");
    String key = UUID.randomUUID().toString();
    problem(send("POST", PATH, teacher.token(), PLATFORM, draft, key), 403, "ACCESS_DENIED");

    Session manager = session("ORG_MANAGER", null);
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
    grant(manager.account(), organization, PERMISSION, "GRANT");
    manager = login(manager);
    problem(send("POST", PATH, manager.token(), organization, draft, key), 403, "ACCESS_DENIED");
    problem(send("POST", PATH, manager.token(), PLATFORM, draft, key), 403, "ACCESS_DENIED");

    Session editor = session("TEACHER", PERMISSION);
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
    assertMatches(
        "listQuestionPackDrafts",
        200,
        send("GET", PATH + "/authoring/drafts", editor.token(), PLATFORM, null, null));
    jdbc.update(
        """
        UPDATE identity.memberships SET status='SUSPENDED' WHERE account_id=? AND workspace_id=?
        """,
        editor.account(),
        PLATFORM);
    problem(send("POST", PATH, editor.token(), PLATFORM, draft, key), 403, "ACCESS_DENIED");

    Session admin = session("SYSTEM_ADMIN", null);
    grant(admin.account(), PLATFORM, PERMISSION, "DENY");
    problem(send("POST", PATH, admin.token(), PLATFORM, draft, key), 403, "ACCESS_DENIED");
  }

  @Test
  void hidesForeignAndPrivatePeerQuestionsAndRestrictsCoverAccess() throws Exception {
    Session admin = session("SYSTEM_ADMIN", null);
    Session peer = session("TEACHER", null);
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
}
