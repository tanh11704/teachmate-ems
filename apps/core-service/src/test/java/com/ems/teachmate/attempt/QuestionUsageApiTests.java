package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class QuestionUsageApiTests extends AttemptApiFixture {
  @Test
  void countsEachPublicationOnceForItsExactVersion() throws Exception {
    Scenario s = scenario(1, 0, -10, 600);
    assertCounts(s, 1, 0);
    assertCounts(s, 2, 1);
    publish(s, s.publicationId(), 1, 1, 200);
    publish(s, UUID.randomUUID(), 1, 1, 200);
    assertCounts(s, 2, 1);

    at(NOW);
    revise(s, 1, "Ôn tập phân số lần hai", 1, 0, "SCORE_AND_CORRECTNESS", 200);
    publish(s, UUID.randomUUID(), 2, 1, 201);
    assertCounts(s, 2, 2);
    assertCounts(s, 1, 0);

    at(NOW.minusSeconds(3600));
    scenario(1, 0, -10, 600); // Same question content in another workspace.
    assertCounts(s, 2, 2);
  }

  @Test
  void checksTenantPermissionsAndHistoricalVisibility() throws Exception {
    Scenario s = scenario(1, 0, -10, 600);
    String route = route(s, 2);
    Actor otherTeacher = member("TEACHER");
    problem(read(otherTeacher, route), 404, "QUESTION_NOT_FOUND");
    mvc.perform(
            get(route).with(jwtFor(otherTeacher)).header("X-Tenant-Id", s.teacher().workspaceId()))
        .andExpect(status().isForbidden());
    problem(read(s.student(), route), 404, "QUESTION_NOT_FOUND");
    problem(read(s.teacher(), route(s, 99)), 404, "QUESTION_NOT_FOUND");
    read(s.teacher(), route(s, 0)).andExpect(status().isUnprocessableContent());
    mvc.perform(get(route).with(jwtFor(s.teacher()))).andExpect(status().isBadRequest());

    jdbc.update(
        """
        INSERT INTO identity.memberships(id, account_id, workspace_id, role, status)
        VALUES (?, ?, ?, 'TEACHER', 'ACTIVE')
        """,
        UUID.randomUUID(),
        otherTeacher.id(),
        s.teacher().workspaceId());
    Actor peer = new Actor(otherTeacher.id(), s.teacher().workspaceId());
    problem(read(peer, route), 404, "QUESTION_NOT_FOUND"); // Other author, PRIVATE question.
    jdbc.update(
        "UPDATE questionbank.questions SET visibility='ORGANIZATION' WHERE workspace_id=? AND id=?",
        s.teacher().workspaceId(),
        UUID.fromString(s.question()));
    read(peer, "/api/v1/questions/" + s.question()).andExpect(status().isOk());
    problem(read(peer, route), 404, "QUESTION_NOT_FOUND"); // Frozen revision is still PRIVATE.

    jdbc.update(
        """
        INSERT INTO identity.account_permission_overrides(account_id, workspace_id, permission_code, effect)
        VALUES (?, ?, 'CONTENT_READ', 'DENY')
        """,
        s.teacher().id(),
        s.teacher().workspaceId());
    read(s.teacher(), route).andExpect(status().isForbidden());
    jdbc.update(
        "DELETE FROM identity.account_permission_overrides WHERE account_id=? AND workspace_id=?",
        s.teacher().id(),
        s.teacher().workspaceId());
    jdbc.update(
        "UPDATE identity.memberships SET status='SUSPENDED' WHERE account_id=?", s.teacher().id());
    read(s.teacher(), route).andExpect(status().isForbidden());
  }

  private void assertCounts(Scenario s, int version, long releases) throws Exception {
    JsonNode counts = data(read(s.teacher(), route(s, version)), 200);
    assertThat(counts.size()).isEqualTo(3);
    assertThat(counts.path("usageCount").asLong()).isEqualTo(releases);
    assertThat(counts.path("exposureCount").asLong(-1)).isZero();
    assertThat(counts.path("answeredCount").asLong(-1)).isZero();
  }

  private String route(Scenario scene, int version) {
    return "/api/v1/questions/" + scene.question() + "/versions/" + version + "/usage-statistics";
  }
}
