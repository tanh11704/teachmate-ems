package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

// A distinct Spring context owns a separate PostgreSQL container for immutable releases.
@TestPropertySource(properties = "spring.application.name=taxonomy-read-test")
class PlatformTaxonomyApiTests extends CurriculumApiTestSupport {
  private static final String SUBJECTS = API + "/platform/subjects";

  @Test
  void readsLatestSnapshotAcrossWorkspacesAndRejectsRevokedMembership() throws Exception {
    Account teacher = register("TEACHING");
    Account secondTeacher = register("TEACHING");
    assertThat(secondTeacher.workspaceId()).isNotEqualTo(teacher.workspaceId());
    UUID subject = UUID.fromString(createSubject(teacher, "Draft name"));
    UUID chapter = UUID.randomUUID(), lesson = UUID.randomUUID(), concept = UUID.randomUUID();
    for (int iteration = 0; iteration < 2; iteration++) {
      UUID release = UUID.randomUUID();
      int version =
          jdbc.queryForObject(
              "SELECT coalesce(max(version), 0) + 1 FROM curriculum.taxonomy_releases",
              Integer.class);
      jdbc.update(
          "INSERT INTO curriculum.taxonomy_releases VALUES (?, ?, 'Test', ?, now())",
          release,
          version,
          teacher.accountId());
      node(release, subject, subject, null, "SUBJECT", "Published " + version, "ACTIVE", 0);
      node(release, chapter, subject, null, "CHAPTER", "Chapter", "ACTIVE", 0);
      node(release, lesson, subject, chapter, "LESSON", "Lesson", "ACTIVE", 0);
      node(release, concept, subject, lesson, "CONCEPT", "Visible", "ACTIVE", 2);
      node(release, UUID.randomUUID(), subject, lesson, "CONCEPT", "First", "ACTIVE", 1);
      node(release, UUID.randomUUID(), subject, lesson, "CONCEPT", "Hidden", "ARCHIVED", 0);
      UUID other = UUID.fromString("10000000-0000-4000-8000-000000000001");
      UUID sameName = UUID.fromString("10000000-0000-4000-8000-000000000002");
      node(release, sameName, sameName, null, "SUBJECT", "Other", "ACTIVE", 1);
      node(release, other, other, null, "SUBJECT", "Other", "ACTIVE", 9);
      JsonNode subjects = data(send("GET", SUBJECTS, null, teacher, null));
      assertThat(subjects.size()).isEqualTo(3);
      assertThat(subjects.get(0).path("id").asString()).isEqualTo(other.toString());
      assertThat(subjects.get(1).path("id").asString()).isEqualTo(sameName.toString());
      assertThat(subjects.get(2).path("id").asString()).isEqualTo(subject.toString());
      assertThat(subjects.get(0).path("version").asInt()).isEqualTo(version);
      assertThat(data(send("GET", SUBJECTS, null, secondTeacher, null))).isEqualTo(subjects);
      JsonNode tree = data(send("GET", SUBJECTS + "/" + subject + "/tree", null, teacher, null));
      assertThat(data(send("GET", SUBJECTS + "/" + subject + "/tree", null, secondTeacher, null)))
          .isEqualTo(tree);
      assertThat(tree.path("subject").path("name").asString()).isEqualTo("Published " + version);
      assertThat(tree.path("version").asInt()).isEqualTo(version);
      JsonNode concepts = tree.path("chapters").get(0).path("lessons").get(0).path("concepts");
      assertThat(concepts.toString()).containsPattern("First.*Visible");
      assertThat(tree.toString()).doesNotContain("Hidden", "Draft name", "Other");
    }
    String path = SUBJECTS + "/" + subject + "/tree";
    assertProblem(
        send("GET", SUBJECTS + "/" + UUID.randomUUID() + "/tree", null, teacher, null),
        404,
        "CURRICULUM_NOT_FOUND");
    assertThat(send("GET", path, null, null, null).statusCode()).isEqualTo(401);
    jdbc.update(
        "UPDATE identity.memberships SET status = 'SUSPENDED' WHERE account_id = ?",
        teacher.accountId());
    assertThat(send("GET", path, null, teacher, null).statusCode()).isEqualTo(403);
    assertThat(send("GET", SUBJECTS, null, teacher, null).statusCode()).isEqualTo(403);
  }

  private void node(Object... values) {
    jdbc.update(
        "INSERT INTO curriculum.taxonomy_release_nodes (release_id, node_id, subject_id, parent_id, node_type, name, status, sort_order) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
        values);
  }
}
