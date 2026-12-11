package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class AttemptReviewApiTests extends AttemptApiFixture {
  @Test
  void flagsAndReviewModeArePersistentIdempotentAndIndependent() throws Exception {
    Scenario s = scenario(1, 0, -10, 600);
    at(NOW);
    JsonNode started = data(start(s.student(), s.assignmentId()), 201);
    String path = "/api/v1/attempts/" + started.path("attemptId").asString();
    String flag = path + "/question-flags/" + s.question();
    String review = path + "/reviews/current";
    assertThat(started.path("review").path("open").asBoolean()).isFalse();
    assertThat(started.path("review").path("flaggedQuestionIds").size()).isZero();
    JsonNode flagged = data(call(s.student(), put(flag), Map.of("enabled", true)), 200);
    assertThat(flagged.path("flaggedQuestionIds").valueStream().map(JsonNode::asString).toList())
        .containsExactly(s.question());
    assertThat(data(call(s.student(), put(flag), Map.of("enabled", true)), 200)).isEqualTo(flagged);

    JsonNode opened = data(call(s.student(), put(review), Map.of("enabled", true)), 200);
    assertThat(opened.path("open").asBoolean()).isTrue();
    assertThat(opened.path("flaggedQuestionIds")).isEqualTo(flagged.path("flaggedQuestionIds"));
    assertThat(data(read(s.student(), path), 200).path("review")).isEqualTo(opened);

    JsonNode unflagged = data(call(s.student(), put(flag), Map.of("enabled", false)), 200);
    assertThat(unflagged.path("flaggedQuestionIds").size()).isZero();
    assertThat(unflagged.path("open").asBoolean()).isTrue();
    JsonNode closed = data(call(s.student(), put(review), Map.of("enabled", false)), 200);
    assertThat(closed.path("open").asBoolean()).isFalse();
    assertThat(data(read(s.student(), path), 200).path("review")).isEqualTo(closed);
  }

  @Test
  void guardsOwnershipMembershipSnapshotValidationAndDeadline() throws Exception {
    Scenario s = scenario(1, 0, -10, 600);
    Actor other = member("STUDENT");
    at(NOW);
    JsonNode started = data(start(s.student(), s.assignmentId()), 201);
    String path = "/api/v1/attempts/" + started.path("attemptId").asString();
    String flag = path + "/question-flags/" + s.question();
    String review = path + "/reviews/current";
    Map<String, Boolean> enable = Map.of("enabled", true);
    problem(call(other, put(review), enable), 404, "ATTEMPT_NOT_FOUND");
    problem(call(s.teacher(), put(flag), enable), 403, "ASSESSMENT_ACCESS_DENIED");
    Actor wrongWorkspace = new Actor(s.student().id(), other.workspaceId());
    problem(call(wrongWorkspace, put(flag), enable), 403, "ASSESSMENT_ACCESS_DENIED");
    problem(
        call(s.student(), put(path + "/question-flags/" + UUID.randomUUID()), enable),
        404,
        "ATTEMPT_ITEM_NOT_FOUND");
    problem(call(s.student(), put(review), Map.of("enabled", "true")), 422, "REVIEW_INVALID")
        .andExpect(jsonPath("$.errors[0].field").value("/enabled"));
    problem(
        call(s.student(), put(review), Map.of("enabled", true, "deadline", "2099-01-01T00:00:00Z")),
        400,
        "INVALID_REQUEST");
    jdbc.update(
        "UPDATE identity.memberships SET status='SUSPENDED' WHERE account_id=?", s.student().id());
    problem(call(s.student(), put(review), enable), 403, "ASSESSMENT_ACCESS_DENIED");
    jdbc.update(
        "UPDATE identity.memberships SET status='ACTIVE' WHERE account_id=?", s.student().id());

    at(Instant.parse(started.path("deadline").asString()));
    problem(call(s.student(), put(review), enable), 409, "ATTEMPT_NOT_IN_PROGRESS");
    problem(call(s.student(), put(flag), enable), 409, "ATTEMPT_NOT_IN_PROGRESS");
    assertThat(data(read(s.student(), path), 200).path("review")).isEqualTo(started.path("review"));
  }
}
