package com.ems.teachmate.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.media.application.port.out.ObjectStorage;
import com.ems.teachmate.notification.application.port.out.NotificationMailDeliveryException;
import com.ems.teachmate.notification.application.port.out.NotificationMailer;
import com.ems.teachmate.notification.application.service.NotificationDeliveryService;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "teachmate.moderation.report-limit.capacity=2")
class ModerationApiTests {
  private static final UUID PLATFORM = UUID.fromString("00000000-0000-4000-8000-000000000001");
  private static final String CASES = "/admin/moderation/cases";
  private static final String APPEALS = "/admin/moderation/appeals";
  private static final String MINE = "/moderation/me/decisions";
  private static final String NOTICES = "/moderation/me/notices";
  private static final String REPORTS = "/abuse-reports";
  private static final String PASSWORD = "long-test-password-123";
  private final HttpClient client = HttpClient.newHttpClient();
  private final List<UUID> admins = new ArrayList<>();

  @Value("${local.server.port}")
  int port;

  @Autowired RecordingAccountMailer mail;
  @Autowired JdbcTemplate jdbc;
  @Autowired ObjectMapper json;
  @Autowired ObjectStorage storage;
  @Autowired NotificationDeliveryService delivery;
  @MockitoBean NotificationMailer notificationsMailer;

  @AfterEach
  void revokeFixtureMemberships() {
    for (UUID id : admins) {
      jdbc.update(
          "UPDATE identity.memberships SET status='LEFT' WHERE account_id=? AND workspace_id=?",
          id,
          PLATFORM);
    }
  }

  @Test
  void receiptsAreMinimalAndRejectSelfDuplicateAndExcessWithoutLeavingOrphanCases()
      throws Exception {
    Session reporter = session(false);
    Session first = session(false);
    Session second = session(false);
    Session third = session(false);
    HttpResponse<String> self = send(REPORTS, reporter, report(reporter));
    problem(self, 422, "MODERATION_SELF_REPORT");
    assertThat(json.readTree(self.body()).path("errors").get(0).path("field").asString())
        .isEqualTo("/targetId");

    JsonNode receipt = data(send(REPORTS, reporter, report(first)));
    assertThat(receipt)
        .isEqualTo(
            json.readTree(
                """
        {"id":"%s","createdAt":"%s","status":"RECEIVED"}
        """
                    .formatted(
                        receipt.path("id").asString(), receipt.path("createdAt").asString())));
    assertThat(UUID.fromString(receipt.path("id").asString())).isNotNull();
    problem(send(REPORTS, reporter, report(first)), 409, "MODERATION_REPORT_DUPLICATE");
    data(send(REPORTS, reporter, report(second)));
    HttpResponse<String> throttled = send(REPORTS, reporter, report(third));
    problem(throttled, 429, "MODERATION_REPORT_RATE_LIMITED");
    assertThat(Long.parseLong(throttled.headers().firstValue("Retry-After").orElseThrow()))
        .isPositive();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM moderation.cases WHERE target_id=?",
                Integer.class,
                third.id()))
        .isZero();
  }

  @Test
  void validatesReportTypeEvidenceAndAllowsStudentToReportTeacher() throws Exception {
    Session student = session(false);
    Session teacher = session(false, "TEACHING");
    Map<String, Object> valid =
        Map.of("targetType", "ACCOUNT", "targetId", teacher.id(), "category", "SPAM");
    assertInvalidReport(
        student,
        "/targetType",
        Map.of("targetType", "QUESTION", "targetId", teacher.id(), "category", "SPAM"));
    assertInvalidReport(
        student,
        "/description",
        Map.of(
            "targetType",
            "ACCOUNT",
            "targetId",
            teacher.id(),
            "category",
            "SPAM",
            "description",
            "a".repeat(1001)));
    assertInvalidReport(
        student,
        "/file",
        Map.of(
            "targetType",
            "ACCOUNT",
            "targetId",
            teacher.id(),
            "category",
            "SPAM",
            "file",
            "fixture"));
    HttpRequest multipart =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + REPORTS))
            .header("Authorization", "Bearer " + student.token())
            .header("Content-Type", "multipart/form-data; boundary=fixture")
            .POST(HttpRequest.BodyPublishers.ofString("--fixture--\r\n"))
            .build();
    problem(
        client.send(multipart, HttpResponse.BodyHandlers.ofString()),
        415,
        "UNSUPPORTED_MEDIA_TYPE");
    JsonNode receipt = data(send(REPORTS, student, valid));
    assertThat(receipt.size()).isEqualTo(3);
    assertThat(receipt.path("status").asString()).isEqualTo("RECEIVED");
  }

  @Test
  void legacyActiveSessionCannotReportWithoutVerifiedMailbox() throws Exception {
    Session reporter = session(false);
    Session target = session(false);
    jdbc.update("UPDATE identity.accounts SET email_verified_at=NULL WHERE id=?", reporter.id());
    problem(send(REPORTS, reporter, report(target)), 403, "MODERATION_ACCESS_DENIED");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM moderation.cases WHERE target_id=?",
                Integer.class,
                target.id()))
        .isZero();
  }

  @Test
  void unknownTargetsConsumeTheSameQuota() throws Exception {
    Session reporter = session(false);
    for (int i = 0; i < 2; i++) {
      problem(
          send(REPORTS, reporter, report(new Session(UUID.randomUUID(), null, null))),
          404,
          "MODERATION_TARGET_NOT_FOUND");
    }
    problem(
        send(REPORTS, reporter, report(new Session(UUID.randomUUID(), null, null))),
        429,
        "MODERATION_REPORT_RATE_LIMITED");
  }

  @Test
  void checksDatabasePermissionWithOldTokenAndRequiresSystemManageForLock() throws Exception {
    Session ordinary = session(false);
    Session admin = session(true);
    problem(send(CASES, ordinary, null), 403, "MODERATION_ACCESS_DENIED");
    assertThat(send(CASES, null, null).statusCode()).isEqualTo(401);
    data(send(CASES, admin, null));
    data(send(REPORTS, admin, report(ordinary)));
    UUID id = caseId(ordinary);
    jdbc.update(
        """
        INSERT INTO identity.account_permission_overrides (account_id,workspace_id,permission_code,effect)
        VALUES (?,?,'SYSTEM_MANAGE','DENY')
        """,
        admin.id(),
        PLATFORM);
    data(send(CASES + "/" + id, admin, null));
    problem(
        send(CASES + "/" + id + "/decisions", admin, decision("LOCK", 1)),
        403,
        "MODERATION_ACCESS_DENIED");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM moderation.decisions WHERE case_id=?", Integer.class, id))
        .isZero();
    jdbc.update(
        "UPDATE identity.memberships SET status='SUSPENDED' WHERE account_id=? AND workspace_id=?",
        admin.id(),
        PLATFORM);
    problem(send(CASES, admin, null), 403, "MODERATION_ACCESS_DENIED");
    problem(send(APPEALS, admin, null), 403, "MODERATION_ACCESS_DENIED");
  }

  @Test
  void concurrentReportsShareOneCaseAndVersionProtectsEvidence() throws Exception {
    Session reporter = session(false);
    Session other = session(false);
    Session target = session(false);
    Session admin = session(true);
    CompletableFuture<HttpResponse<String>> first = sendAsync(REPORTS, reporter, report(target));
    CompletableFuture<HttpResponse<String>> duplicate =
        sendAsync(REPORTS, reporter, report(target));
    CompletableFuture<HttpResponse<String>> independent = sendAsync(REPORTS, other, report(target));
    assertThat(
            List.of(
                first.get(15, TimeUnit.SECONDS).statusCode(),
                duplicate.get(15, TimeUnit.SECONDS).statusCode()))
        .containsExactlyInAnyOrder(200, 409);
    data(independent.get(15, TimeUnit.SECONDS));

    UUID id = caseId(target);
    HttpResponse<String> response = send(CASES + "/" + id, admin, null);
    JsonNode detail = data(response);
    assertThat(detail.path("reportCount").asInt()).isEqualTo(2);
    assertThat(detail.path("version").asInt()).isEqualTo(2);
    assertThat(detail.path("reports").size()).isEqualTo(2);
    assertThat(detail.path("reports").get(0).size()).isEqualTo(3);
    assertThat(response.body())
        .doesNotContain(
            "reporterId",
            reporter.id().toString(),
            reporter.email(),
            other.id().toString(),
            other.email(),
            target.email());
    problem(
        send(CASES + "/" + id + "/decisions", admin, decision("WARN", 1)),
        409,
        "MODERATION_STATE_CONFLICT");
    HttpResponse<String> nonInteger =
        send(
            CASES + "/" + id + "/decisions",
            admin,
            Map.of("action", "WARN", "reason", "Lý do mẫu", "expectedVersion", 2.5));
    problem(nonInteger, 422, "VALIDATION_ERROR");
    assertThat(json.readTree(nonInteger.body()).path("errors").get(0).path("field").asString())
        .isEqualTo("/expectedVersion");
    data(send(REPORTS, reporter, report(other)));
    JsonNode page = data(send(CASES + "?status=OPEN&limit=1", admin, null));
    assertThat(page.path("items").size()).isEqualTo(1);
    assertThat(page.path("hasMore").asBoolean()).isTrue();
    String cursor = page.path("nextCursor").asString();
    JsonNode next = data(send(CASES + "?status=OPEN&limit=1&cursor=" + cursor, admin, null));
    assertThat(next.path("items").get(0).path("id"))
        .isNotEqualTo(page.path("items").get(0).path("id"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"WARN", "HIDE_AVATAR", "LOCK"})
  void decisionsPersistAuditAndApplyOnlyRequestedEnforcement(String action) throws Exception {
    Session reporter = session(false);
    Session target = session(false);
    Session moderator = session(true);
    UUID media = seedAvatar(target);

    data(send(REPORTS, reporter, report(target)));
    UUID id = caseId(target);
    String decisionPath = CASES + "/" + id + "/decisions";
    HttpResponse<String> result = send(decisionPath, moderator, decision(action, 1));
    assertThat(data(result).path("action").asString()).isEqualTo(action);
    UUID decisionId = UUID.fromString(data(result).path("id").asString());
    problem(send(decisionPath, moderator, decision(action, 1)), 409, "MODERATION_STATE_CONFLICT");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM moderation.decisions WHERE case_id=?", Integer.class, id))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                """
        SELECT count(*) FROM notification.notices
        WHERE kind='MODERATION' AND event_id=? AND recipient_id=? AND email_status='SKIPPED'
        """,
                Integer.class,
                decisionId,
                target.id()))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                """
        SELECT count(*) FROM notification.moderation_lock_emails WHERE decision_id=?
        """,
                Integer.class,
                decisionId))
        .isEqualTo(action.equals("LOCK") ? 1 : 0);
    assertThat(
            jdbc.queryForObject(
                """
        SELECT count(*) FROM platform.audit_trail WHERE source='MODERATION' AND target_id=?
        AND (changes::text LIKE '%Mô tả mẫu.%' OR reason LIKE '%Mô tả mẫu.%')
        """,
                Integer.class, id.toString()))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                """
        SELECT count(*) FROM platform.audit_trail WHERE source='MODERATION' AND action=? AND target_id=?
        """,
                Integer.class,
                "CASE_" + action,
                id.toString()))
        .isEqualTo(1);

    String correlation = result.headers().firstValue("X-Correlation-ID").orElseThrow();
    assertThat(
            jdbc.queryForObject(
                """
        SELECT correlation_id FROM moderation.decisions WHERE id=?
        """,
                String.class,
                decisionId))
        .isEqualTo(correlation);
    assertThatThrownBy(
            () ->
                jdbc.update("UPDATE moderation.decisions SET reason='test' WHERE id=?", decisionId))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(() -> jdbc.update("DELETE FROM moderation.decisions WHERE id=?", decisionId))
        .isInstanceOf(DataAccessException.class);

    UUID attached =
        jdbc.queryForObject(
            "SELECT avatar_media_id FROM identity.accounts WHERE id=?", UUID.class, target.id());
    assertThat(attached).isEqualTo(action.equals("HIDE_AVATAR") ? null : media);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM platform.media_assets WHERE id=? AND deleted_at IS NULL",
                Integer.class,
                media))
        .isEqualTo(1);
    HttpResponse<String> targetRequest = send(MINE, target, null);
    if (action.equals("LOCK")) {
      assertThat(targetRequest.statusCode()).isEqualTo(401);
      assertThat(
              jdbc.queryForObject(
                  """
          SELECT count(*) FROM platform.audit_trail
          WHERE source='PLATFORM_ADMIN' AND action='ACCOUNT_LOCKED' AND correlation_id=?
          """,
                  Integer.class,
                  correlation))
          .isEqualTo(1);
    } else {
      assertThat(data(targetRequest).get(0).path("action").asString()).isEqualTo(action);
    }
    if (action.equals("HIDE_AVATAR")) {
      assertThat(data(send("/auth/me", target, null)).path("avatarUrl").asString())
          .isEqualTo("/profile-defaults/account-avatar.svg");
      try (java.io.InputStream stream = storage.get("fixture-avatar-" + media).content()) {
        assertThat(stream.readAllBytes()).containsExactly((byte) 42);
      }
    }
  }

  @Test
  void reporterNoticesAreIdenticalForResolvedAndDismissedCases() throws Exception {
    Session reporter = session(false, "PARENTING");
    Session secondReporter = session(false);
    Session target = session(false);
    Session moderator = session(true);
    data(send(REPORTS, reporter, report(target)));
    data(send(REPORTS, secondReporter, report(target)));
    UUID resolved = caseId(target);
    data(send(CASES + "/" + resolved + "/decisions", moderator, decision("HIDE_AVATAR", 2)));
    data(send(REPORTS, reporter, report(target)));
    UUID dismissed = caseId(target);
    assertThat(dismissed).isNotEqualTo(resolved);
    data(send(CASES + "/" + dismissed + "/decisions", moderator, decision("DISMISS", 1)));

    JsonNode items = data(send(NOTICES, reporter, null)).path("items");
    assertThat(items.size()).isEqualTo(2);
    for (JsonNode item : items) {
      assertThat(item.path("title").asString()).isEqualTo("Báo cáo của bạn đã được xử lý");
      assertThat(item.path("body").asString())
          .isEqualTo("Cảm ơn bạn đã giúp giữ TeachMate an toàn.");
      assertThat(item.path("emailStatus").asString()).isEqualTo("SKIPPED");
      assertThat(item.toString())
          .doesNotContain(target.id().toString(), moderator.email(), "DISMISS", "HIDE_AVATAR");
    }
    assertThat(data(send(NOTICES, secondReporter, null)).path("items").size()).isEqualTo(1);
    assertThat(data(send(NOTICES, target, null)).path("items").size()).isEqualTo(1);
    problem(
        send(NOTICES + "/" + items.get(0).path("id").asString(), secondReporter, null),
        404,
        "NOTIFICATION_NOT_FOUND");
    assertThat(
            jdbc.queryForObject(
                """
        SELECT count(*) FROM notification.moderation_lock_emails WHERE recipient_id IN (?,?)
        """,
                Integer.class,
                reporter.id(),
                target.id()))
        .isZero();
  }

  @Test
  void lockEmailRetriesAfterCommitAndSuccessfullyCompletesOnlyOneQueueEntry() throws Exception {
    Session reporter = session(false);
    Session target = session(false, "TEACHING");
    Session moderator = session(true);
    data(send(REPORTS, reporter, report(target)));
    UUID id = caseId(target);
    JsonNode decision = data(send(CASES + "/" + id + "/decisions", moderator, decision("LOCK", 1)));
    UUID decisionId = UUID.fromString(decision.path("id").asString());
    Instant deadline =
        Instant.parse(decision.path("decidedAt").asString()).plus(Duration.ofDays(14));
    verify(notificationsMailer, never()).sendModerationLock(eq(target.email()), any());
    doThrow(new NotificationMailDeliveryException())
        .doNothing()
        .when(notificationsMailer)
        .sendModerationLock(target.email(), deadline);

    delivery.deliverModerationLocks(100, 5);
    assertThat(
            jdbc.queryForObject(
                """
        SELECT status || ':' || attempts FROM notification.moderation_lock_emails WHERE decision_id=?
        """,
                String.class,
                decisionId))
        .isEqualTo("PENDING:1");
    assertThat(send(MINE, target, null).statusCode()).isEqualTo(401);
    jdbc.update(
        "UPDATE notification.moderation_lock_emails SET next_attempt_at=now() WHERE decision_id=?",
        decisionId);
    delivery.deliverModerationLocks(100, 5);
    delivery.deliverModerationLocks(100, 5);
    verify(notificationsMailer, times(2)).sendModerationLock(target.email(), deadline);
    verify(notificationsMailer, never()).sendModerationLock(eq(reporter.email()), any());
    assertThat(
            jdbc.queryForObject(
                """
        SELECT status || ':' || attempts FROM notification.moderation_lock_emails WHERE decision_id=?
        """,
                String.class,
                decisionId))
        .isEqualTo("SENT:2");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM moderation.decisions WHERE id=?", Integer.class, decisionId))
        .isEqualTo(1);
  }

  @Test
  void onlyTargetMayAppealAndAnotherModeratorCanReverseWarning() throws Exception {
    Session reporter = session(false);
    Session target = session(false);
    Session moderator = session(true);
    Session reviewer = session(true);
    data(send(REPORTS, reporter, report(target)));
    UUID id = caseId(target);
    JsonNode decision = data(send(CASES + "/" + id + "/decisions", moderator, decision("WARN", 1)));
    String path = MINE + "/" + decision.path("id").asString() + "/appeals";
    HttpResponse<String> own = send(MINE, target, null);
    assertThat(data(own).size()).isEqualTo(1);
    assertThat(own.body())
        .doesNotContain(reporter.email(), moderator.email(), "Lý do nội bộ", "moderator");
    assertThat(data(send(MINE, reporter, null)).size()).isZero();
    Map<String, String> statement = Map.of("statement", "Đề nghị kiểm tra lại.");
    problem(send(path, reporter, statement), 422, "MODERATION_APPEAL_NOT_ALLOWED");
    problem(
        send(MINE + "/" + UUID.randomUUID() + "/appeals", reporter, statement),
        422,
        "MODERATION_APPEAL_NOT_ALLOWED");
    JsonNode appeal = data(send(path, target, statement));
    problem(send(path, target, statement), 409, "MODERATION_APPEAL_EXISTS");
    String appealId = appeal.path("id").asString();
    assertThat(data(send(APPEALS + "?status=OPEN", reviewer, null)).toString()).contains(appealId);
    String resolutionPath = APPEALS + "/" + appealId + "/resolution";
    Map<String, String> resolution = Map.of("outcome", "OVERTURN", "reason", "Đã kiểm tra.");
    problem(send(resolutionPath, moderator, resolution), 403, "MODERATION_ACCESS_DENIED");
    assertThat(data(send(resolutionPath, reviewer, resolution)).path("status").asString())
        .isEqualTo("OVERTURNED");
    problem(send(resolutionPath, reviewer, resolution), 409, "MODERATION_STATE_CONFLICT");
    JsonNode detail = data(send(CASES + "/" + id, reviewer, null));
    assertThat(detail.path("decisions").get(1).path("action").asString()).isEqualTo("REVERSE");
    assertThat(detail.path("appeals").get(0).path("status").asString()).isEqualTo("OVERTURNED");
    JsonNode personalNotices = data(send(NOTICES, target, null)).path("items");
    assertThat(personalNotices.size()).isEqualTo(2);
    assertThat(personalNotices.toString())
        .contains("Khiếu nại của bạn đã được giải quyết")
        .doesNotContain(reviewer.email(), moderator.email(), reporter.email(), "Đã kiểm tra.");
    assertThat(data(send(NOTICES, reporter, null)).path("items").size()).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                """
        SELECT count(*) FROM platform.audit_trail
        WHERE source='MODERATION' AND action='APPEAL_OVERTURNED' AND target_id=?
        """,
                Integer.class,
                id.toString()))
        .isEqualTo(1);
  }

  @Test
  void overturningOldLockLeavesANewerIndependentLockInForce() throws Exception {
    Session reporter = session(false);
    Session target = session(false);
    Session moderator = session(true);
    Session reviewer = session(true);
    data(send(REPORTS, reporter, report(target)));
    UUID id = caseId(target);
    JsonNode original = data(send(CASES + "/" + id + "/decisions", moderator, decision("LOCK", 1)));
    String appealPath = MINE + "/" + original.path("id").asString() + "/appeals";
    assertThat(send(appealPath, target, Map.of("statement", "Yêu cầu xem lại.")).statusCode())
        .isEqualTo(401);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM moderation.appeals WHERE decision_id=?",
                Integer.class,
                UUID.fromString(original.path("id").asString())))
        .isZero();
    String targetAdminPath = "/admin/accounts/" + target.id();
    data(send(targetAdminPath + "/unlock", reviewer, Map.of("reason", "Mở khóa hỗ trợ.")));
    String token =
        data(send("/auth/login", null, Map.of("email", target.email(), "password", PASSWORD)))
            .path("accessToken")
            .asString();
    Session unlocked = new Session(target.id(), token, target.email());
    JsonNode appeal =
        data(send(appealPath, unlocked, Map.of("statement", "Đề nghị xét lại lần khóa đầu.")));
    JsonNode newer =
        data(send(targetAdminPath + "/lock", reviewer, Map.of("reason", "Khóa độc lập.")));

    JsonNode result =
        data(
            send(
                APPEALS + "/" + appeal.path("id").asString() + "/resolution",
                reviewer,
                Map.of("outcome", "OVERTURN", "reason", "Đảo lần khóa đầu.")));
    assertThat(result.path("status").asString()).isEqualTo("OVERTURNED");
    assertThat(
            jdbc.queryForObject(
                "SELECT current_lock_action_id FROM identity.accounts WHERE id=?",
                UUID.class,
                target.id()))
        .isEqualTo(UUID.fromString(newer.path("id").asString()));
    assertThat(send(MINE, unlocked, null).statusCode()).isEqualTo(401);
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM identity.accounts WHERE id=?", String.class, target.id()))
        .isEqualTo("SUSPENDED");
  }

  private UUID seedAvatar(Session owner) {
    UUID id = UUID.randomUUID();
    storage.put("fixture-avatar-" + id, new ByteArrayInputStream(new byte[] {42}), 1, "image/png");
    jdbc.update(
        """
        INSERT INTO platform.media_assets (id,owner_account_id,purpose,object_key,original_filename,
          content_type,size_bytes) VALUES (?,?,'ACCOUNT_AVATAR',?,'fixture.png','image/png',1)
        """,
        id,
        owner.id(),
        "fixture-avatar-" + id);
    jdbc.update("UPDATE identity.accounts SET avatar_media_id=? WHERE id=?", id, owner.id());
    return id;
  }

  private UUID caseId(Session target) {
    return jdbc.queryForObject(
        "SELECT id FROM moderation.cases WHERE target_id=? AND status='OPEN'",
        UUID.class,
        target.id());
  }

  private Session session(boolean admin) throws Exception {
    return session(admin, "LEARNING");
  }

  private Session session(boolean admin, String intent) throws Exception {
    String email = "moderation-fixture-" + UUID.randomUUID() + "@example.test";
    JsonNode session =
        data(TestAccounts.registerVerified(client, port, mail, email, PASSWORD, intent));
    UUID id = UUID.fromString(session.path("user").path("id").asString());
    String token = session.path("accessToken").asString();
    if (admin) {
      jdbc.update(
          """
          INSERT INTO identity.memberships(id,account_id,workspace_id,role,status)
          VALUES (?,?,?,'SYSTEM_ADMIN','ACTIVE')
          """,
          UUID.randomUUID(),
          id,
          PLATFORM);
      admins.add(id);
      token =
          data(send("/auth/login", null, Map.of("email", email, "password", PASSWORD)))
              .path("accessToken")
              .asString();
    }
    return new Session(id, token, email);
  }

  private void assertInvalidReport(Session reporter, String pointer, Object body) throws Exception {
    HttpResponse<String> response = send(REPORTS, reporter, body);
    problem(response, 422, "VALIDATION_ERROR");
    assertThat(json.readTree(response.body()).path("errors").get(0).path("field").asString())
        .isEqualTo(pointer);
  }

  private static Map<String, String> report(Session target) {
    return Map.of(
        "targetType",
        "ACCOUNT",
        "targetId",
        target.id().toString(),
        "category",
        "HARASSMENT",
        "description",
        "Mô tả mẫu.");
  }

  private static Map<String, Object> decision(String action, int version) {
    return Map.of("action", action, "reason", "Lý do nội bộ", "expectedVersion", version);
  }

  private void problem(HttpResponse<String> response, int status, String code) {
    assertThat(response.statusCode()).isEqualTo(status);
    assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    assertThat(json.readTree(response.body()).path("code").asString()).isEqualTo(code);
  }

  private JsonNode data(HttpResponse<String> response) {
    assertThat(response.statusCode()).as("HTTP response: %s", response.body()).isEqualTo(200);
    return json.readTree(response.body()).path("data");
  }

  private HttpResponse<String> send(String path, Session session, Object body) throws Exception {
    return client.send(request(path, session, body), HttpResponse.BodyHandlers.ofString());
  }

  private CompletableFuture<HttpResponse<String>> sendAsync(
      String path, Session session, Object body) {
    return client.sendAsync(request(path, session, body), HttpResponse.BodyHandlers.ofString());
  }

  private HttpRequest request(String path, Session session, Object body) {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + path))
            .timeout(Duration.ofSeconds(15));
    if (session != null) {
      builder.header("Authorization", "Bearer " + session.token());
    }
    if (body != null) {
      builder
          .header("Content-Type", "application/json")
          .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
    }
    return builder.build();
  }

  private record Session(UUID id, String token, String email) {}
}
