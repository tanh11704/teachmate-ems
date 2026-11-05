package com.ems.teachmate.assessment;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.assessment.application.port.in.ConfigureAssessmentPolicy;
import com.ems.teachmate.assessment.application.port.in.QuestionRepetitionSelection;
import com.ems.teachmate.assessment.application.port.out.QuestionExposureHistory;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.net.URI;
import java.net.http.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.*;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class QuestionRepetitionApiTests {
  @Value("${local.server.port}")
  int port;

  @Autowired RecordingAccountMailer accountMail;
  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate jdbc;
  @Autowired TransactionTemplate transactions;
  @Autowired ConfigureAssessmentPolicy configuration;
  private final HttpClient client = HttpClient.newHttpClient();
  private static final String POLICY =
      """
      {"durationSeconds":3600,"maxAttempts":2,"feedbackReleaseMode":"AFTER_WINDOW_CLOSE",
      "feedbackDetailLevel":"SCORE_AND_CORRECTNESS",
      "shuffleQuestions":true,"shuffleAnswers":false,"opensAt":"2026-10-17T08:00:00+07:00",
      "closesAt":"2026-10-17T10:00:00+07:00","reconnectGraceSeconds":60}
      """;

  @Autowired QuestionRepetitionSelection selector;
  @Autowired QuestionExposureHistory exposures;

  private String withRepetition(String repetition) {
    return POLICY
        .trim()
        .replace(
            "\"reconnectGraceSeconds\":60}",
            "\"reconnectGraceSeconds\":60,\"repetition\":" + repetition + "}");
  }

  private UUID accountOf(Session session) {
    return jdbc.queryForObject(
        "SELECT account_id FROM identity.memberships WHERE workspace_id=?::uuid LIMIT 1",
        UUID.class,
        session.tenant());
  }

  private TenantContext context(Session session) {
    return new TenantContext(
        UUID.fromString(session.tenant()), accountOf(session), "repetition-test");
  }

  @Test
  void roundTripsVersionedRepetitionAndDefaultsOmittedRequests() throws Exception {
    Session teacher = register("TEACHING");
    String path = "/api/v1/assessments/" + UUID.randomUUID();
    String mixed =
        withRepetition(
            "{\"mode\":\"MIXED\",\"unseenPercent\":70,\"minReuseIntervalDays\":14,\"maxExposuresPerStudent\":3}");
    HttpResponse<String> created = request("PUT", path, body(0, mixed), teacher);
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    assertThat(
            data(created)
                .path("policySnapshot")
                .path("policy")
                .path("repetition")
                .path("unseenPercent")
                .asInt())
        .isEqualTo(70);
    assertThat(request("PUT", path, body(0, mixed), teacher).statusCode()).isEqualTo(200);
    assertThat(
            data(request("GET", path, null, teacher))
                .path("policySnapshot")
                .path("policy")
                .path("repetition")
                .path("mode")
                .asString())
        .isEqualTo("MIXED");
    assertThat(request("PUT", path, body(1, POLICY), teacher).statusCode()).isEqualTo(200);
    assertThat(
            data(request("GET", path, null, teacher))
                .path("policySnapshot")
                .path("policy")
                .path("repetition")
                .path("mode")
                .asString())
        .isEqualTo("ALLOW_REPEAT");
    assertThat(
            data(request("GET", path + "/policy-versions/1", null, teacher))
                .path("policy")
                .path("repetition")
                .path("minReuseIntervalDays")
                .asInt())
        .isEqualTo(14);
    HttpResponse<String> preview =
        request(
            "POST",
            "/api/v1/assessments/policy-previews",
            withRepetition("{\"mode\":\"UNSEEN_ONLY\"}"),
            teacher);
    assertThat(preview.statusCode()).isEqualTo(200);
    assertThat(data(preview).path("warnings").toString())
        .contains("UNSEEN_ONLY_MAY_REDUCE_COVERAGE");
    assertThat(
            request(
                    "POST",
                    "/api/v1/assessments/policy-previews",
                    withRepetition("{\"mode\":\"ALLOW_REPEAT\",\"minReuseIntervalDays\":0}"),
                    teacher)
                .statusCode())
        .isEqualTo(200);
  }

  @Test
  void invalidCombinationsUseNestedPointersAndVietnameseMessages() throws Exception {
    Session teacher = register("TEACHING");
    String path = "/api/v1/assessments/" + UUID.randomUUID();
    for (String repetition :
        List.of("{\"mode\":\"MIXED\"}", "{\"mode\":\"ALLOW_REPEAT\",\"unseenPercent\":70}")) {
      HttpResponse<String> invalid =
          request("PUT", path, body(0, withRepetition(repetition)), teacher);
      assertThat(invalid.statusCode()).as(invalid.body()).isEqualTo(422);
      assertThat(json.readTree(invalid.body()).path("errors").get(0).path("field").asString())
          .isEqualTo("/policy/repetition/unseenPercent");
      assertThat(json.readTree(invalid.body()).path("errors").get(0).path("message").asString())
          .contains("Tỷ lệ câu chưa gặp");
    }
    HttpResponse<String> invalidInterval =
        request(
            "PUT",
            path,
            body(0, withRepetition("{\"mode\":\"UNSEEN_ONLY\",\"minReuseIntervalDays\":0}")),
            teacher);
    assertThat(invalidInterval.statusCode()).isEqualTo(422);
    assertThat(json.readTree(invalidInterval.body()).path("errors").get(0).path("field").asString())
        .isEqualTo("/policy/repetition/minReuseIntervalDays");
    for (String repetition :
        List.of(
            "{\"mode\":\"ALLOW_REPEAT\",\"minReuseIntervalDays\":-1}",
            "{\"mode\":\"ALLOW_REPEAT\",\"maxExposuresPerStudent\":101}",
            "{}")) {
      assertThat(request("PUT", path, body(0, withRepetition(repetition)), teacher).statusCode())
          .isEqualTo(422);
    }
  }

  @Test
  void selectionIsStudentAndWorkspaceScopedAndDecisionIsAppendOnly() throws Exception {
    Session teacher = register("TEACHING");
    Session other = register("TEACHING");
    Session student = register("LEARNING");
    Session otherStudent = register("LEARNING");
    UUID studentId = accountOf(student);
    UUID assessmentId = UUID.randomUUID();
    TenantContext tenant = context(teacher);
    TenantContext foreign = context(other);
    String path = "/api/v1/assessments/" + assessmentId;
    assertThat(
            request("PUT", path, body(0, withRepetition("{\"mode\":\"UNSEEN_ONLY\"}")), teacher)
                .statusCode())
        .isEqualTo(201);
    UUID a = UUID.randomUUID();
    UUID b = UUID.randomUUID();
    UUID c = UUID.randomUUID();
    UUID attempt = UUID.randomUUID();
    Instant submittedAt = Instant.parse("2026-10-01T00:00:00Z");
    transactions.executeWithoutResult(
        status -> {
          exposures.recordExposure(tenant, studentId, attempt, a, submittedAt);
          exposures.recordExposure(tenant, studentId, attempt, a, submittedAt.plusSeconds(1));
          exposures.recordExposure(foreign, studentId, attempt, b, submittedAt);
          exposures.recordExposure(
              tenant, accountOf(otherStudent), UUID.randomUUID(), c, submittedAt);
        });
    assertThat(exposures.find(tenant, studentId, List.of(a, b)).get(a).exposureCount())
        .isEqualTo(1);
    QuestionRepetitionSelection.RepetitionDecision decision =
        selector.select(tenant, assessmentId, 1, studentId, List.of(a, b, c), 3);
    assertThat(decision.selection().selected())
        .extracting(RepetitionSelection.SelectedQuestion::questionId)
        .containsExactly(b, c);
    assertThat(decision.selection().shortfall()).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT policy_version FROM assessment.question_selection_decisions WHERE id=?",
                Integer.class,
                decision.decisionId()))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForList(
                "SELECT question_id FROM assessment.question_selection_decision_items WHERE decision_id=? ORDER BY position",
                UUID.class,
                decision.decisionId()))
        .containsExactly(b, c);
    assertThatThrownBy(() -> selector.select(foreign, assessmentId, 1, studentId, List.of(a), 1))
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            exception -> assertThat(exception.code()).isEqualTo("ASSESSMENT_NOT_FOUND"));
    for (String table :
        List.of(
            "policy_snapshots",
            "question_selection_decisions",
            "question_selection_decision_items")) {
      String condition =
          table.equals("policy_snapshots")
              ? "assessment_id"
              : table.equals("question_selection_decisions") ? "id" : "decision_id";
      UUID id = table.equals("policy_snapshots") ? assessmentId : decision.decisionId();
      assertThatThrownBy(
              () ->
                  jdbc.update("DELETE FROM assessment." + table + " WHERE " + condition + "=?", id))
          .isInstanceOf(org.springframework.dao.DataAccessException.class);
      String column =
          table.equals("policy_snapshots")
              ? "version"
              : table.equals("question_selection_decisions") ? "shortfall" : "position";
      assertThatThrownBy(
              () ->
                  jdbc.update(
                      "UPDATE assessment."
                          + table
                          + " SET "
                          + column
                          + "="
                          + column
                          + " WHERE "
                          + condition
                          + "=?",
                      id))
          .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }
  }

  @Test
  void outcomeUpdatesAreMonotonicAndLatestGradedOutcomeIsUsed() throws Exception {
    Session teacher = register("TEACHING");
    TenantContext tenant = context(teacher);
    UUID student = accountOf(register("LEARNING"));
    UUID question = UUID.randomUUID();
    UUID attempt = UUID.randomUUID();
    Instant now = Instant.parse("2026-10-28T00:00:00Z");
    transactions.executeWithoutResult(
        status -> {
          exposures.recordExposure(tenant, student, attempt, question, now.minusSeconds(86400));
          exposures.recordOutcome(
              tenant, attempt, question, QuestionExposureStats.ExposureOutcome.INCORRECT, now);
          exposures.recordOutcome(
              tenant,
              attempt,
              question,
              QuestionExposureStats.ExposureOutcome.CORRECT,
              now.minusSeconds(1));
          exposures.recordOutcome(
              tenant, attempt, question, QuestionExposureStats.ExposureOutcome.CORRECT, now);
        });
    assertThat(exposures.find(tenant, student, List.of(question)).get(question).lastOutcome())
        .isEqualTo(QuestionExposureStats.ExposureOutcome.INCORRECT);
    UUID laterAttempt = UUID.randomUUID();
    transactions.executeWithoutResult(
        status -> {
          exposures.recordExposure(tenant, student, laterAttempt, question, now.plusSeconds(1));
        });
    assertThat(exposures.find(tenant, student, List.of(question)).get(question).lastOutcome())
        .isEqualTo(QuestionExposureStats.ExposureOutcome.INCORRECT);
    transactions.executeWithoutResult(
        status ->
            exposures.recordOutcome(
                tenant,
                laterAttempt,
                question,
                QuestionExposureStats.ExposureOutcome.CORRECT,
                now.plusSeconds(2)));
    assertThat(exposures.find(tenant, student, List.of(question)).get(question).lastOutcome())
        .isEqualTo(QuestionExposureStats.ExposureOutcome.CORRECT);
  }

  @Test
  void mixedBackfillIsPersistedAndPermissionChecksStillApply() throws Exception {
    Session teacher = register("TEACHING");
    UUID id = UUID.randomUUID();
    String path = "/api/v1/assessments/" + id;
    String mixed = withRepetition("{\"mode\":\"MIXED\",\"unseenPercent\":70}");
    assertThat(request("PUT", path, body(0, mixed), teacher).statusCode()).isEqualTo(201);
    UUID student = accountOf(register("LEARNING"));
    QuestionRepetitionSelection.RepetitionDecision result =
        selector.select(
            context(teacher),
            id,
            1,
            student,
            List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()),
            3);
    assertThat(result.selection().ratioAdjusted()).isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT ratio_adjusted FROM assessment.question_selection_decisions WHERE id=?",
                Boolean.class,
                result.decisionId()))
        .isTrue();
    UUID account = accountOf(teacher);
    jdbc.update(
        "UPDATE identity.memberships SET role='REVIEWER' WHERE account_id=? AND workspace_id=?::uuid",
        account,
        teacher.tenant());
    assertThat(request("GET", path, null, teacher).statusCode()).isEqualTo(200);
    assertThat(request("PUT", path, body(1, mixed), teacher).statusCode()).isEqualTo(403);
  }

  private String body(int version, String policy) {
    return "{\"title\":\"Đề Toán\",\"type\":\"QUIZ\",\"expectedVersion\":"
        + version
        + ",\"policy\":"
        + policy
        + "}";
  }

  private JsonNode data(HttpResponse<String> response) {
    return json.readTree(response.body()).path("data");
  }

  private Session register(String intent) throws Exception {
    HttpResponse<String> response =
        TestAccounts.registerVerified(
            client,
            port,
            accountMail,
            "policy-" + UUID.randomUUID() + "@example.test",
            "long-test-password-123",
            intent);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    JsonNode session = data(response);
    return new Session(
        session.path("accessToken").asString(),
        session.path("user").path("memberships").get(0).path("workspaceId").asString());
  }

  private HttpResponse<String> request(String method, String path, String body, Session session)
      throws Exception {
    return client.send(build(method, path, body, session), HttpResponse.BodyHandlers.ofString());
  }

  private HttpRequest build(String method, String path, String body, Session session) {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body));
    if (session != null) {
      builder.header("Authorization", "Bearer " + session.token());
      if (session.tenant() != null) builder.header("X-Tenant-Id", session.tenant());
    }
    return builder.build();
  }

  private record Session(String token, String tenant) {}
}
