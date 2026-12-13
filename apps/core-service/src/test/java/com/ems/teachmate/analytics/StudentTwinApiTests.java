package com.ems.teachmate.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ems.teachmate.analytics.application.port.in.StudentTwinIngestion;
import com.ems.teachmate.analytics.application.port.out.MaturityPolicySource;
import com.ems.teachmate.analytics.domain.model.MaturityPolicy;
import com.ems.teachmate.attempt.AttemptApiFixture;
import com.ems.teachmate.questionbank.application.port.in.QuestionSnapshotUseCase;
import com.ems.teachmate.questionbank.application.query.QuestionVersionRef;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.support.TestConcepts;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;

class StudentTwinApiTests extends AttemptApiFixture {
  private static final MaturityPolicy TEST_POLICY_NOT_D13 =
      new MaturityPolicy("test-only", true, 2, 2, 3, 3, Duration.ofDays(7));
  @Autowired StudentTwinIngestion ingestion;
  @Autowired QuestionSnapshotUseCase snapshots;
  @MockitoSpyBean MaturityPolicySource policies;

  @Test
  void exposesFourQuizzesAndOtherSourcesWhileKeepingTwoConceptsAtDifferentMaturity()
      throws Exception {
    Scenario s = scenario(1, 0, -60, 600);
    Actor peer = member("STUDENT");
    join(peer, s.classroomId(), joinCode(s));
    for (int i = 0; i < 4; i++) {
      submitAndIngest(assignType(s, s.student(), s.enrollment(), s.concept(), "QUIZ"), false);
    }
    JsonNode fourQuizzes = data(read(s.teacher(), twin(s)), 200);
    assertThat(fourQuizzes.path("policy").path("configured").asBoolean()).isFalse();
    JsonNode firstConcept = fourQuizzes.path("concepts").get(0);
    assertThat(firstConcept.path("attemptCount").asInt()).isEqualTo(4);
    assertThat(firstConcept.path("maturity").asString()).isEqualTo("INSUFFICIENT_DATA");
    assertThat(firstConcept.path("masteryEstimate").isNull()).isTrue();

    submitAndIngest(s, false);
    submitAndIngest(assignType(s, s.student(), s.enrollment(), s.concept(), "MOCK"), false);
    submitAndIngest(assignType(s, s.student(), s.enrollment(), s.concept(), "DIAGNOSTIC"), true);
    submitAndIngest(assignType(s, s.student(), s.enrollment(), s.concept(), "DRILL"), false);
    String otherConcept =
        TestConcepts.concept(jdbc, s.teacher().workspaceId(), "decimals", "ACTIVE").toString();
    submitAndIngest(assignType(s, peer, null, otherConcept, "QUIZ"), false);

    JsonNode profile =
        data(
            read(s.teacher(), twin(s)).andExpect(header().string("Cache-Control", "no-store")),
            200);
    assertThat(profile.path("student").path("accountId").asString())
        .isEqualTo(s.student().id().toString());
    assertThat(profile.path("asOf").asString()).isEqualTo(NOW.toString());
    JsonNode known = concept(profile, s.concept());
    assertThat(known.path("sources").valueStream().map(JsonNode::asString))
        .containsExactlyInAnyOrder("QUIZ", "HOMEWORK", "MOCK", "DIAGNOSTIC", "DRILL");
    assertThat(known.path("attemptCount").asInt()).isEqualTo(8);
    assertThat(known.path("validItemCount").asInt()).isEqualTo(8);
    assertThat(known.path("history").size()).isEqualTo(8);
    assertThat(known.path("evidence").valueStream())
        .allSatisfy(
            evidence -> {
              assertThat(evidence.path("observedAt").asString()).isEqualTo(NOW.toString());
              assertThat(evidence.path("quality").asString()).isEqualTo("VALID");
              assertThat(evidence.path("policyVersion").asString()).isEqualTo("d13-unconfigured");
              assertThat(evidence.path("unansweredCount").asInt()).isEqualTo(1);
              assertThat(evidence.path("itemCount").asInt()).isEqualTo(1);
            });
    JsonNode missing = concept(profile, otherConcept);
    assertThat(missing.path("maturity").asString()).isEqualTo("NEW");
    assertThat(missing.path("masteryEstimate").isNull()).isTrue();
    assertThat(missing.path("evidence").size()).isZero();

    at(NOW.plusSeconds(1));
    doReturn(TEST_POLICY_NOT_D13).when(policies).current();
    ingestion.reconcile(2);
    ingestion.reconcile(2);
    JsonNode updated = concept(data(read(s.teacher(), twin(s)), 200), s.concept());
    assertThat(updated.path("maturity").asString()).isEqualTo("ESTABLISHED");
    assertThat(updated.path("history").size()).isEqualTo(9);
    assertThat(updated.path("history").get(0).path("policyVersion").asString())
        .isEqualTo("test-only");
    assertThat(updated.path("history").get(1).path("policyVersion").asString())
        .isEqualTo("d13-unconfigured");
    assertThat(updated.path("evidence").size()).isEqualTo(8);
  }

  @Test
  void latestScoreVersionContributesOnceAndPreservesPendingEvidence() throws Exception {
    Scenario s = mixedQuestionScenario();
    String rawAttempt = started(s);
    String shortQuestion =
        data(read(s.student(), PATH + "/" + rawAttempt), 200)
            .path("items")
            .valueStream()
            .filter(item -> "SHORT_ANSWER".equals(item.path("type").asString()))
            .findFirst()
            .orElseThrow()
            .path("questionId")
            .asString();
    data(
        call(
            s.student(),
            put(PATH + "/" + rawAttempt + "/answers/" + shortQuestion),
            Map.of("text", "1,", "expectedVersion", 0)),
        200);
    data(submit(s.student(), rawAttempt, UUID.randomUUID(), Map.of(shortQuestion, 1)), 200);
    UUID attempt = UUID.fromString(rawAttempt);
    UUID workspace = s.teacher().workspaceId();
    ingestion.ingest(UUID.randomUUID(), workspace, attempt, 1, "twin-test");
    JsonNode pending = concept(data(read(s.teacher(), twin(s)), 200), s.concept());
    assertThat(pending.path("maturity").asString()).isEqualTo("NEW");
    assertThat(pending.path("evidence").get(0).path("quality").asString())
        .isEqualTo("PENDING_MANUAL_REVIEW");

    assertThat(pending.path("evidence").get(0).path("pendingReviewCount").asInt()).isEqualTo(2);
    assertThat(pending.path("evidence").get(0).path("answeredCount").asInt()).isEqualTo(1);
    assertThat(pending.path("evidence").get(0).path("unansweredCount").asInt()).isEqualTo(4);

    // Simulate the future manual grading writer while keeping the score and results append-only.
    jdbc.update(
        """
        INSERT INTO attempt.attempt_scores(workspace_id, attempt_id, score_version, ruleset,
          status, auto_score, max_score, scored_at, graded_at)
        SELECT workspace_id, attempt_id, 2, ruleset, 'GRADED', 0.5, max_score, scored_at, scored_at
        FROM attempt.attempt_scores WHERE workspace_id=? AND attempt_id=? AND score_version=1
        """,
        workspace,
        attempt);
    jdbc.update(
        """
        INSERT INTO attempt.attempt_item_results(workspace_id, attempt_id, score_version, question_id,
          question_version, position, question_type, raw_answer, normalized_answer, outcome, score, max_score)
        SELECT workspace_id, attempt_id, 2, question_id, question_version, position, question_type,
          raw_answer, normalized_answer,
          CASE WHEN score IS NOT NULL THEN outcome
               WHEN raw_answer IS NULL THEN 'UNANSWERED' ELSE 'PARTIALLY_CORRECT' END,
          COALESCE(score, CASE WHEN raw_answer IS NULL THEN 0 ELSE 0.5 END), max_score
        FROM attempt.attempt_item_results WHERE workspace_id=? AND attempt_id=? AND score_version=1
        """,
        workspace,
        attempt);

    doReturn(TEST_POLICY_NOT_D13).when(policies).current();
    ingestion.reconcile(1);
    ingestion.ingest(UUID.randomUUID(), workspace, attempt, 1, "twin-test");
    JsonNode graded = concept(data(read(s.teacher(), twin(s)), 200), s.concept());
    assertThat(graded.path("attemptCount").asInt()).isEqualTo(1);
    assertThat(graded.path("evidence").size()).isEqualTo(2);
    assertThat(graded.path("evidence").get(0).path("quality").asString()).isEqualTo("VALID");
    assertThat(graded.path("evidence").get(0).path("earnedScore").decimalValue())
        .isEqualByComparingTo("0.5");

    submitAndIngest(assignType(s, s.student(), s.enrollment(), s.concept(), "QUIZ"), false);
    JsonNode emerging = concept(data(read(s.teacher(), twin(s)), 200), s.concept());
    assertThat(emerging.path("maturity").asString()).isEqualTo("EMERGING");
    assertThat(emerging.path("masteryEstimate").decimalValue()).isEqualByComparingTo("0.0417");
  }

  @Test
  void classroomAndEnrollmentScopeHoldAfterRemovalAndForReadOnlyReviewer() throws Exception {
    Scenario a = scenario(1, 0, -60, 600);
    String attemptA = submitAndIngest(a, false);
    Actor otherTeacher = workspaceMember("TEACHER", a.teacher().workspaceId());
    at(NOW.minusSeconds(100));
    JsonNode classroomB = createClassroom(otherTeacher);
    String classroomId = classroomB.path("id").asString();
    String enrollmentB = join(a.student(), classroomId, classroomB.path("joinCode").asString());
    Scenario b =
        assignType(
            new Scenario(
                otherTeacher,
                a.student(),
                classroomId,
                enrollmentB,
                null,
                null,
                null,
                a.concept(),
                null),
            a.student(),
            enrollmentB,
            a.concept(),
            "QUIZ");
    String attemptB = submitAndIngest(b, false);
    JsonNode profile = data(read(a.teacher(), twin(a)), 200);
    assertThat(profile.toString())
        .contains(attemptA)
        .doesNotContain(attemptB, b.assignmentId().toString());
    read(a.teacher(), twin(b)).andExpect(status().isNotFound());
    problem(
        read(a.teacher(), enrollPath(a.classroomId(), enrollmentB) + "/student-twin"),
        404,
        "STUDENT_TWIN_NOT_FOUND");

    Actor reviewer = workspaceMember("REVIEWER", a.teacher().workspaceId());
    read(reviewer, twin(a)).andExpect(status().isNotFound());
    jdbc.update(
        """
        INSERT INTO classroom.collaborators(id, workspace_id, classroom_id, account_id, role, status,
          invited_by, invited_at, expires_at)
        VALUES (?, ?, ?, ?, 'ASSISTANT', 'ACTIVE', ?, now(), now() + INTERVAL '168 hours')
        """,
        UUID.randomUUID(),
        a.teacher().workspaceId(),
        UUID.fromString(a.classroomId()),
        reviewer.id(),
        a.teacher().id());
    read(reviewer, twin(a)).andExpect(status().isOk());
    read(reviewer, twin(b)).andExpect(status().isNotFound());

    String classroomPath = "/api/v1/classrooms/" + a.classroomId();
    read(reviewer, classroomPath + "/enrollments").andExpect(status().isForbidden());
    read(reviewer, classroomPath + "/groups").andExpect(status().isForbidden());
    read(reviewer, classroomPath + "/collaborators").andExpect(status().isForbidden());

    at(NOW.plusSeconds(1));
    data(
        call(a.teacher(), post(enrollPath(a.classroomId(), a.enrollment()) + "/remove"), Map.of()),
        200);
    assertThat(data(read(a.teacher(), twin(a)), 200).toString()).contains(attemptA);
  }

  @Test
  void refusesMissingTenantUnrelatedTeachersStudentParentAndSuspendedMembership() throws Exception {
    Scenario s = scenario(1, 0, -60, 600);
    Actor outsider = member("TEACHER");
    mvc.perform(get(twin(s)).with(jwtFor(s.teacher()))).andExpect(status().isBadRequest());
    mvc.perform(
            get(twin(s)).with(jwtFor(outsider)).header("X-Tenant-Id", s.teacher().workspaceId()))
        .andExpect(status().isForbidden());
    read(outsider, twin(s)).andExpect(status().isNotFound());
    read(workspaceMember("TEACHER", s.teacher().workspaceId()), twin(s))
        .andExpect(status().isNotFound());
    read(workspaceMember("STUDENT", s.teacher().workspaceId()), twin(s))
        .andExpect(status().isForbidden());
    read(workspaceMember("PARENT", s.teacher().workspaceId()), twin(s))
        .andExpect(status().isForbidden());
    jdbc.update(
        "UPDATE identity.memberships SET status='SUSPENDED' WHERE account_id=? AND workspace_id=?",
        s.teacher().id(),
        s.teacher().workspaceId());
    read(s.teacher(), twin(s)).andExpect(status().isForbidden());
  }

  @Test
  void pinnedConceptsRequireTheOwnedSubmittedAttemptAndItsPublication() throws Exception {
    Scenario s = scenario(1, 0, -60, 600);
    String running = started(s);
    UUID attempt = UUID.fromString(running);
    TenantContext student =
        new TenantContext(s.teacher().workspaceId(), s.student().id(), "twin-test");
    List<QuestionVersionRef> refs =
        List.of(new QuestionVersionRef(UUID.fromString(s.question()), 2));
    assertThatThrownBy(
            () -> snapshots.publishedConceptsForAttempt(student, s.publicationId(), null, refs))
        .isInstanceOf(QuestionAccessDeniedException.class);
    assertThatThrownBy(
            () -> snapshots.publishedConceptsForAttempt(student, s.publicationId(), attempt, refs))
        .isInstanceOf(QuestionAccessDeniedException.class);
    data(submit(s.student(), running, UUID.randomUUID(), Map.of()), 200);
    assertThat(snapshots.publishedConceptsForAttempt(student, s.publicationId(), attempt, refs))
        .singleElement()
        .satisfies(
            q -> assertThat(q.concepts().getFirst().conceptId().toString()).isEqualTo(s.concept()));
    TenantContext different =
        new TenantContext(s.teacher().workspaceId(), s.teacher().id(), "twin-test");
    assertThatThrownBy(
            () ->
                snapshots.publishedConceptsForAttempt(different, s.publicationId(), attempt, refs))
        .isInstanceOf(QuestionAccessDeniedException.class);
    assertThatThrownBy(
            () -> snapshots.publishedConceptsForAttempt(student, UUID.randomUUID(), attempt, refs))
        .isInstanceOf(QuestionAccessDeniedException.class);
  }

  private Scenario assignType(
      Scenario target, Actor student, String enrollment, String concept, String type)
      throws Exception {
    at(NOW.minusSeconds(100));
    String item = question(target.teacher(), concept, "Câu hỏi minh họa");
    Scenario draft =
        new Scenario(
            target.teacher(),
            student,
            target.classroomId(),
            enrollment,
            UUID.randomUUID(),
            UUID.randomUUID(),
            null,
            concept,
            item);
    revise(
        draft, 0, "Bài minh họa", 1, 0, "SCORE_AND_CORRECTNESS", "AFTER_WINDOW_CLOSE", 201, type);
    items(draft, 0, item);
    publish(draft, draft.publicationId(), 1, 1, 201);
    UUID assignment = assign(draft, -60, 600, "DIAGNOSTIC".equals(type));
    return new Scenario(
        draft.teacher(),
        student,
        draft.classroomId(),
        enrollment,
        draft.assessmentId(),
        draft.publicationId(),
        assignment,
        concept,
        item);
  }

  private String submitAndIngest(Scenario s, boolean reconcile) throws Exception {
    String attempt = started(s);
    data(submit(s.student(), attempt, UUID.randomUUID(), Map.of()), 200);
    if (reconcile) ingestion.reconcile(3);
    UUID id = UUID.fromString(attempt);
    UUID event = UUID.randomUUID();
    ingestion.ingest(event, s.teacher().workspaceId(), id, 1, "twin-test");
    ingestion.ingest(event, s.teacher().workspaceId(), id, 1, "twin-test");
    return attempt;
  }

  private Actor workspaceMember(String role, UUID workspace) {
    Actor account = member(role);
    jdbc.update(
        """
        INSERT INTO identity.memberships(id, account_id, workspace_id, role, status)
        VALUES (?, ?, ?, ?, 'ACTIVE')
        """,
        UUID.randomUUID(),
        account.id(),
        workspace,
        role);
    return new Actor(account.id(), workspace);
  }

  private String joinCode(Scenario s) {
    return jdbc.queryForObject(
        "SELECT join_code FROM classroom.classrooms WHERE workspace_id=? AND id=?",
        String.class,
        s.teacher().workspaceId(),
        UUID.fromString(s.classroomId()));
  }

  private JsonNode createClassroom(Actor teacher) throws Exception {
    return data(
        call(
            teacher,
            post("/api/v1/classrooms").header("Idempotency-Key", UUID.randomUUID()),
            Map.of("name", "Lớp minh họa", "subject", "Toán")),
        201);
  }

  private String join(Actor student, String classroom, String code) throws Exception {
    return data(
            call(
                student,
                post("/api/v1/classrooms/join"),
                Map.of("classroomId", classroom, "code", code)),
            200)
        .path("id")
        .asString();
  }

  private static JsonNode concept(JsonNode twin, String id) {
    return twin.path("concepts")
        .valueStream()
        .filter(c -> c.path("conceptId").asString().equals(id))
        .findFirst()
        .orElseThrow();
  }

  private static String twin(Scenario s) {
    return enrollPath(s.classroomId(), s.enrollment()) + "/student-twin";
  }

  private static String enrollPath(String classroom, String enrollment) {
    return "/api/v1/classrooms/" + classroom + "/enrollments/" + enrollment;
  }
}
