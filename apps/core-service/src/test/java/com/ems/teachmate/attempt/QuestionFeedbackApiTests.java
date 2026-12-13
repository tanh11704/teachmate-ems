package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ems.teachmate.attempt.application.port.out.ProcessingConsent;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;

class QuestionFeedbackApiTests extends AttemptApiFixture {
  private static final Map<String, String> REPORT =
      Map.of("category", "WRONG_ANSWER_KEY", "comment", "Em nghĩ đáp án là C.");

  @MockitoSpyBean ProcessingConsent consent;

  @Test
  void acceptsBeforeReleaseAndReplaysIdenticalTrimmedFeedbackWithoutAnEvent() throws Exception {
    Scenario s = scoringScenario("MANUAL_RELEASE", "FULL_EXPLANATION", false);
    String attempt = started(s);
    data(submit(s.student(), attempt, UUID.randomUUID(), Map.of()), 200);
    assertThat(
            data(read(s.student(), PATH + "/" + attempt + "/result"), 200)
                .path("feedback")
                .path("available")
                .asBoolean())
        .isFalse();

    String path = reportPath(attempt, s.question());
    JsonNode receipt =
        data(
            call(
                s.student(),
                post(path),
                Map.of(
                    "category",
                    "WRONG_ANSWER_KEY",
                    "comment",
                    "  Em nghĩ đáp án là C.  ",
                    "correctAnswer",
                    "C")),
            201);
    assertThat(receipt.path("comment").asString()).isEqualTo(REPORT.get("comment"));
    assertThat(receipt.path("status").asString()).isEqualTo("OPEN");
    assertThat(data(call(s.student(), post(path), REPORT), 200)).isEqualTo(receipt);
    problem(
            call(s.student(), post(path), Map.of("category", "OTHER", "comment", "Bổ sung.")),
            409,
            "QUESTION_FEEDBACK_ALREADY_SUBMITTED")
        .andExpect(jsonPath("$.detail").value("Em đã gửi phản hồi cho câu này."));
    assertThat(
            jdbc.queryForMap(
                """
        SELECT workspace_id, student_id, question_id, category, status
        FROM attempt.question_feedback WHERE attempt_id = ?
        """,
                UUID.fromString(attempt)))
        .containsAllEntriesOf(
            Map.of(
                "workspace_id",
                s.teacher().workspaceId(),
                "student_id",
                s.student().id(),
                "question_id",
                UUID.fromString(s.question()),
                "category",
                "WRONG_ANSWER_KEY",
                "status",
                "OPEN"));
    assertThat(
            jdbc.queryForObject(
                """
        SELECT count(*) FROM platform.domain_event_outbox
        WHERE tenant_id = ? AND event_type = 'question.feedback.submitted'
        """,
                Integer.class,
                s.teacher().workspaceId()))
        .isZero();
    JsonNode detail = data(read(s.teacher(), assignmentPath(s) + "/results/" + attempt), 200);
    assertThat(
            detail
                .path("items")
                .valueStream()
                .filter(item -> item.path("questionId").asString().equals(s.question()))
                .findFirst()
                .orElseThrow()
                .path("correctAnswer")
                .path("choiceKey")
                .asString())
        .isEqualTo("A");
  }

  @Test
  void rejectsInvalidOrUnauthorizedFeedbackAndShowsFieldPointers() throws Exception {
    Scenario s = scenario(1, 0, -10, 600);
    String attempt = started(s);
    String path = reportPath(attempt, s.question());
    problem(call(s.student(), post(path), REPORT), 409, "ATTEMPT_NOT_SUBMITTED");
    data(submit(s.student(), attempt, UUID.randomUUID(), Map.of()), 200);
    problem(
        call(s.student(), post(reportPath(attempt, UUID.randomUUID().toString())), REPORT),
        404,
        "ATTEMPT_ITEM_NOT_FOUND");
    problem(call(member("STUDENT"), post(path), REPORT), 404, "ATTEMPT_NOT_FOUND");
    problem(
        read(member("STUDENT"), PATH + "/" + attempt + "/question-feedback"),
        404,
        "ATTEMPT_NOT_FOUND");

    invalid(s, path, "ILLEGAL", "Có lỗi.", "/category");
    invalid(s, path, "OTHER", "  \n\t  ", "/comment");
    invalid(s, path, "OTHER", "a".repeat(1001), "/comment");
    doReturn(false).when(consent).allowed(s.student().id());
    problem(call(s.student(), post(path), REPORT), 403, "GUARDIAN_CONSENT_REQUIRED");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM attempt.question_feedback WHERE attempt_id = ?",
                Integer.class,
                UUID.fromString(attempt)))
        .isZero();
  }

  @Test
  void classroomReaderCanListButOnlyManagerCanDismissAndStudentSeesStatus() throws Exception {
    Scenario s = scenario(1, 0, -10, 600);
    jdbc.update(
        "UPDATE identity.accounts SET display_name = 'Học sinh kiểm thử' WHERE id = ?",
        s.student().id());
    String attempt = started(s);
    data(submit(s.student(), attempt, UUID.randomUUID(), Map.of()), 200);
    JsonNode receipt =
        data(call(s.student(), post(reportPath(attempt, s.question())), REPORT), 201);
    String list = assignmentPath(s) + "/question-feedback";
    String dismissal = list + "/" + receipt.path("feedbackId").asString() + "/dismissal";
    membershipRole(s.teacher(), "REVIEWER");
    JsonNode first = data(read(s.teacher(), list), 200).path("feedback").get(0);
    assertThat(first.path("position").asInt()).isEqualTo(1);
    assertThat(first.path("student").path("displayName").asString()).isEqualTo("Học sinh kiểm thử");
    assertThat(first.path("category").asString()).isEqualTo("WRONG_ANSWER_KEY");
    assertThat(first.path("createdAt").asString()).isEqualTo(receipt.path("createdAt").asString());
    for (Actor actor : List.of(s.teacher(), s.student())) {
      call(actor, post(dismissal), Map.of()).andExpect(status().isForbidden());
    }
    read(s.student(), list).andExpect(status().isForbidden());
    read(member("TEACHER"), list).andExpect(status().isNotFound());
    membershipRole(s.teacher(), "TEACHER");
    jdbc.update(
        """
        INSERT INTO identity.account_permission_overrides (account_id, workspace_id, permission_code, effect)
        VALUES (?, ?, 'CLASSROOM_READ', 'DENY')
        """,
        s.teacher().id(),
        s.teacher().workspaceId());
    read(s.teacher(), list).andExpect(status().isForbidden());
    jdbc.update(
        "DELETE FROM identity.account_permission_overrides WHERE account_id = ? AND workspace_id = ?",
        s.teacher().id(),
        s.teacher().workspaceId());

    JsonNode closed =
        data(call(s.teacher(), post(dismissal), Map.of("note", "Đã đối chiếu.")), 200);
    assertThat(closed.path("status").asString()).isEqualTo("DISMISSED");
    assertThat(closed.path("closeNote").asString()).isEqualTo("Đã đối chiếu.");
    problem(call(s.teacher(), post(dismissal), Map.of()), 409, "QUESTION_FEEDBACK_CLOSED");
    assertThat(
            data(read(s.student(), PATH + "/" + attempt + "/question-feedback"), 200)
                .path("feedback")
                .get(0)
                .path("status")
                .asString())
        .isEqualTo("DISMISSED");
    assertThat(
            jdbc.queryForObject(
                """
        SELECT count(*) FROM platform.audit_trail
        WHERE tenant_id = ? AND action = 'ATTEMPT_QUESTION_FEEDBACK_DISMISSED' AND target_id = ?
        """,
                Integer.class,
                s.teacher().workspaceId(),
                s.assignmentId().toString()))
        .isEqualTo(1);
  }

  private void invalid(Scenario s, String path, String category, String comment, String field)
      throws Exception {
    problem(
            call(s.student(), post(path), Map.of("category", category, "comment", comment)),
            422,
            "QUESTION_FEEDBACK_INVALID")
        .andExpect(jsonPath("$.errors[0].field").value(field));
  }

  private void membershipRole(Actor actor, String role) {
    jdbc.update(
        "UPDATE identity.memberships SET role = ? WHERE account_id = ? AND workspace_id = ?",
        role,
        actor.id(),
        actor.workspaceId());
  }

  private static String reportPath(String attempt, String question) {
    return PATH + "/" + attempt + "/questions/" + question + "/feedback";
  }

  private static String assignmentPath(Scenario s) {
    return s.assessmentPath() + "/assignments/" + s.assignmentId();
  }
}
