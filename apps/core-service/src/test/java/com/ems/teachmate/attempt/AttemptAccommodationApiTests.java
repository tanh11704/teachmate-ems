package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

class AttemptAccommodationApiTests extends AttemptApiFixture {
  private static final String REVISIONS = "assessment.assignment_accommodation_revisions";

  @Test
  void snapshotsOnlyTheRecipientAndKeepsAnExtendedAttemptOpenAfterClosing() throws Exception {
    Actor peer = member("STUDENT");
    Scenario s = scenarioWithPeer(peer);
    String resource = accommodation(s, s.student().id());
    at(NOW);
    assertThat(data(read(s.teacher(), resource), 200).path("extraTimeSeconds").asInt()).isZero();
    JsonNode first = data(configure(s, 600, " Cần thêm thời gian. "), 200);
    assertThat(first.path("configuredBy").asString()).isEqualTo(s.teacher().id().toString());
    assertThat(first.path("configuredAt").asString()).isEqualTo(NOW.toString());
    assertThat(first.path("reason").asString()).isEqualTo("Cần thêm thời gian.");
    assertThat(data(configure(s, 600, "Cần thêm thời gian."), 200)).isEqualTo(first);
    assertThat(revisions(s)).isEqualTo(1);

    JsonNode attempt =
        data(
            call(
                s.student(),
                post(PATH),
                Map.of(
                    "assignmentId",
                    s.assignmentId(),
                    "deadline",
                    NOW.plusSeconds(7200),
                    "extraTimeSeconds",
                    7200,
                    "studentId",
                    peer.id())),
            201);
    String id = attempt.path("attemptId").asString();
    Instant deadline = NOW.plusSeconds(900);
    assertThat(attempt.path("deadline").asString()).isEqualTo(deadline.toString());
    assertThat(attempt.path("deadlineExtendedBeyondClose").asBoolean()).isTrue();
    assertThat(attempt.has("reason")).isFalse();
    assertThat(attempt.has("accommodationId")).isFalse();
    assertThat(
            jdbc.queryForObject(
                    "SELECT accommodation_revision_id FROM attempt.attempts WHERE id=?",
                    UUID.class,
                    UUID.fromString(id))
                .toString())
        .isEqualTo(first.path("accommodationId").asString());

    JsonNode ordinary = data(start(peer, s.assignmentId()), 201);
    assertThat(ordinary.path("deadline").asString()).isEqualTo(NOW.plusSeconds(300).toString());
    assertThat(ordinary.path("deadlineExtendedBeyondClose").asBoolean()).isFalse();
    problem(read(peer, PATH + "/" + id), 404, "ATTEMPT_NOT_FOUND");
    JsonNode revoked = data(configure(s, 0, "Kết thúc hỗ trợ."), 200);
    assertThat(revoked.path("previousExtraTimeSeconds").asInt()).isEqualTo(600);
    assertThat(revisions(s)).isEqualTo(2);

    at(NOW.plusSeconds(300));
    read(s.student(), "/api/v1/student-assignments?status=OPEN&size=1")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.totalItems").value(1))
        .andExpect(jsonPath("$.data.items[0].resumable").value(true));
    read(s.student(), "/api/v1/student-assignments?status=DONE")
        .andExpect(jsonPath("$.data.totalItems").value(0));
    read(peer, "/api/v1/student-assignments?status=OPEN")
        .andExpect(jsonPath("$.data.totalItems").value(0));
    JsonNode resumed = data(start(s.student(), s.assignmentId()), 200);
    assertThat(resumed.path("attemptId").asString()).isEqualTo(id);
    assertThat(resumed.path("deadline").asString()).isEqualTo(deadline.toString());
    problem(start(peer, s.assignmentId()), 409, "ATTEMPT_WINDOW_CLOSED");
    at(deadline);
    problem(start(s.student(), s.assignmentId()), 409, "ATTEMPT_WINDOW_CLOSED");
    assertThat(countAttempts(s.assignmentId())).isEqualTo(2);
  }

  @Test
  void requiresManagementAndCurrentMembershipAndValidatesAgainstPublishedDuration()
      throws Exception {
    Scenario s = scenario(1, 600, -60, 300);
    at(NOW);
    String resource = accommodation(s, s.student().id());
    read(s.student(), resource).andExpect(status().isForbidden());
    Actor otherTeacher = member("TEACHER");
    problem(read(otherTeacher, resource), 404, "ASSIGNMENT_NOT_FOUND");
    problem(read(s.teacher(), accommodation(s, UUID.randomUUID())), 404, "ASSIGNMENT_NOT_FOUND");
    problem(configure(s, 601, "Lý do"), 422, "INVALID_ASSIGNMENT_ACCOMMODATION")
        .andExpect(jsonPath("$.errors[0].field").value("/extraTimeSeconds"));
    problem(configure(s, -1, "Lý do"), 422, "INVALID_ASSIGNMENT_ACCOMMODATION");
    problem(configure(s, 1, "   "), 422, "INVALID_ASSIGNMENT_ACCOMMODATION")
        .andExpect(jsonPath("$.errors[0].field").value("/reason"));
    problem(
        call(s.teacher(), put(resource), Map.of("extraTimeSeconds", 1)),
        422,
        "INVALID_ASSIGNMENT_ACCOMMODATION");
    problem(
        call(s.teacher(), put(resource), Map.of("extraTimeSeconds", 1.5, "reason", "Lý do")),
        422,
        "INVALID_ASSIGNMENT_ACCOMMODATION");
    assertThat(revisions(s)).isZero();
    data(configure(s, 600, "Lý do"), 200);
    jdbc.update(
        "UPDATE identity.memberships SET status='SUSPENDED' WHERE account_id=? AND workspace_id=?",
        s.teacher().id(),
        s.teacher().workspaceId());
    read(s.teacher(), resource).andExpect(status().isForbidden());
  }

  @Test
  void concurrentRetriesWriteOneImmutableRevisionAndUnlimitedDurationCapsAtOneDay()
      throws Exception {
    Scenario s = scenario(1, 0, -60, 300);
    at(NOW);
    problem(configure(s, 86401, "Lý do"), 422, "INVALID_ASSIGNMENT_ACCOMMODATION");
    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      Future<JsonNode> first = pool.submit(() -> data(configure(s, 86400, "Lý do"), 200));
      Future<JsonNode> retry = pool.submit(() -> data(configure(s, 86400, "Lý do"), 200));
      JsonNode revision = first.get(15, TimeUnit.SECONDS);
      assertThat(retry.get(15, TimeUnit.SECONDS)).isEqualTo(revision);
      UUID id = UUID.fromString(revision.path("accommodationId").asString());
      assertThatThrownBy(
              () -> jdbc.update("UPDATE " + REVISIONS + " SET reason='x' WHERE id=?", id))
          .isInstanceOf(DataAccessException.class)
          .hasMessageContaining("immutable");
      assertThatThrownBy(() -> jdbc.update("DELETE FROM " + REVISIONS + " WHERE id=?", id))
          .isInstanceOf(DataAccessException.class)
          .hasMessageContaining("immutable");
    }
    assertThat(revisions(s)).isEqualTo(1);
    assertThat(data(start(s.student(), s.assignmentId()), 201).path("deadline").asString())
        .isEqualTo(NOW.plusSeconds(86700).toString());
  }

  private ResultActions configure(Scenario s, int seconds, String reason) throws Exception {
    return call(
        s.teacher(),
        put(accommodation(s, s.student().id())),
        Map.of("extraTimeSeconds", seconds, "reason", reason));
  }

  private static String accommodation(Scenario s, UUID student) {
    return s.assessmentPath()
        + "/assignments/"
        + s.assignmentId()
        + "/recipients/"
        + student
        + "/accommodation";
  }

  private int revisions(Scenario s) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM " + REVISIONS + " WHERE assignment_id=?",
        Integer.class,
        s.assignmentId());
  }
}
