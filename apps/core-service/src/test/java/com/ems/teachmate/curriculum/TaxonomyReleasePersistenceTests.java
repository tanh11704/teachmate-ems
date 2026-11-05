package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TeachMateApplication;
import com.ems.teachmate.curriculum.application.port.out.TaxonomyReleaseStore;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.curriculum.domain.model.CurriculumNodeType;
import com.ems.teachmate.curriculum.domain.model.PlatformWorkspace;
import com.ems.teachmate.curriculum.domain.model.TaxonomyNodeStatus;
import com.ems.teachmate.curriculum.domain.model.TaxonomyRelease;
import com.ems.teachmate.curriculum.domain.model.TaxonomyReleaseNode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

class TaxonomyReleasePersistenceTests {
  private static final Instant NOW = Instant.parse("2026-11-03T00:00:00Z");

  @ParameterizedTest
  @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
  void rejectsNonPositiveVersion(int version) {
    assertThatThrownBy(() -> release(UUID.randomUUID(), version, "Snapshot"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @ParameterizedTest
  @ValueSource(strings = {"releaseId", "nodeId", "nodeType", "subjectId", "name", "status"})
  void rejectsMissingRequiredNodeField(String field) {
    UUID id = UUID.randomUUID();
    assertThatThrownBy(
            () ->
                new TaxonomyReleaseNode(
                    field.equals("releaseId") ? null : id,
                    field.equals("nodeId") ? null : id,
                    field.equals("nodeType") ? null : CurriculumNodeType.SUBJECT,
                    field.equals("subjectId") ? null : id,
                    null,
                    field.equals("name") ? null : "Subject",
                    null,
                    null,
                    null,
                    field.equals("status") ? null : TaxonomyNodeStatus.ACTIVE,
                    0))
        .isInstanceOf(NullPointerException.class)
        .hasMessage(field);
  }

  @Test
  void validatesAndTrimsReleaseNotes() {
    for (String note : new String[] {null, " ", "x".repeat(501)}) {
      assertThatThrownBy(() -> release(UUID.randomUUID(), 1, note))
          .isInstanceOfSatisfying(
              InvalidCurriculumDataException.class,
              error -> {
                assertThat(error.errorCode()).isEqualTo(CurriculumErrorCode.TAXONOMY_NOTE_INVALID);
                assertThat(error.field()).isEqualTo("/note");
              });
    }
    assertThat(release(UUID.randomUUID(), 1, " x ").note()).isEqualTo("x");
    assertThat(release(UUID.randomUUID(), 1, " " + "x".repeat(500) + " ").note()).hasSize(500);
  }

  @Test
  void readsOnlyTheSelectedSnapshotAndChoosesLatestByVersion() {
    // Immutable releases cannot be cleaned from the database shared by other test classes.
    try (PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")) {
      postgres.start();
      try (ConfigurableApplicationContext context =
          new SpringApplicationBuilder(TeachMateApplication.class)
              .profiles("test")
              .run(
                  "--server.port=0",
                  "--spring.datasource.url=" + postgres.getJdbcUrl(),
                  "--spring.datasource.username=" + postgres.getUsername(),
                  "--spring.datasource.password=" + postgres.getPassword())) {
        JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
        TaxonomyReleaseStore store = context.getBean(TaxonomyReleaseStore.class);
        assertThat(store.findLatest()).isEmpty();
        assertThat(store.findNodes(UUID.randomUUID())).isEmpty();
        UUID first = UUID.randomUUID();
        UUID latest = UUID.randomUUID();
        UUID subject = UUID.randomUUID();
        UUID chapter = UUID.randomUUID();
        UUID lesson = UUID.randomUUID();
        UUID concept = UUID.randomUUID();
        insertRelease(jdbc, first, 1, NOW.plusSeconds(60));
        insertRelease(jdbc, latest, 2, NOW);
        insertNode(jdbc, first, subject, subject, null, "SUBJECT", "Old", "ACTIVE", 0);
        insertNode(jdbc, latest, concept, subject, lesson, "CONCEPT", "Hidden", "ARCHIVED", 3);
        insertNode(jdbc, latest, lesson, subject, chapter, "LESSON", "Lesson", "ACTIVE", 2);
        insertNode(jdbc, latest, chapter, subject, subject, "CHAPTER", "Chapter", "ACTIVE", 1);
        insertNode(jdbc, latest, subject, subject, null, "SUBJECT", "New", "ACTIVE", 0);

        assertThat(store.findLatest()).contains(release(latest, 2, "Snapshot"));
        List<TaxonomyReleaseNode> nodes = store.findNodes(latest);
        assertThat(nodes)
            .extracting(TaxonomyReleaseNode::nodeType)
            .containsExactly(
                CurriculumNodeType.SUBJECT,
                CurriculumNodeType.CHAPTER,
                CurriculumNodeType.LESSON,
                CurriculumNodeType.CONCEPT);
        assertThat(nodes)
            .filteredOn(node -> node.nodeId().equals(subject) || node.nodeId().equals(concept))
            .containsExactly(
                new TaxonomyReleaseNode(
                    latest,
                    subject,
                    CurriculumNodeType.SUBJECT,
                    subject,
                    null,
                    "New",
                    "Description",
                    "Lớp 12",
                    "GDPT 2018",
                    TaxonomyNodeStatus.ACTIVE,
                    0),
                new TaxonomyReleaseNode(
                    latest,
                    concept,
                    CurriculumNodeType.CONCEPT,
                    subject,
                    lesson,
                    "Hidden",
                    "Description",
                    "Lớp 12",
                    "GDPT 2018",
                    TaxonomyNodeStatus.ARCHIVED,
                    3));
        assertThat(store.findNodes(first))
            .extracting(TaxonomyReleaseNode::name)
            .containsExactly("Old");
      }
    }
  }

  private static TaxonomyRelease release(UUID id, int version, String note) {
    return new TaxonomyRelease(id, version, note, PlatformWorkspace.SYSTEM_ACCOUNT_ID, NOW);
  }

  private static void insertRelease(JdbcTemplate jdbc, UUID id, int version, Instant time) {
    jdbc.update(
        """
        INSERT INTO curriculum.taxonomy_releases (id, version, note, published_by, published_at)
        VALUES (?, ?, 'Snapshot', ?, ?)
        """,
        id,
        version,
        PlatformWorkspace.SYSTEM_ACCOUNT_ID,
        java.sql.Timestamp.from(time));
  }

  private static void insertNode(
      JdbcTemplate jdbc,
      UUID release,
      UUID node,
      UUID subject,
      UUID parent,
      String type,
      String name,
      String status,
      int order) {
    jdbc.update(
        """
        INSERT INTO curriculum.taxonomy_release_nodes
          (release_id, node_id, subject_id, parent_id, node_type, name, description,
           grade_level, framework, status, sort_order)
        VALUES (?, ?, ?, ?, ?, ?, 'Description', 'Lớp 12', 'GDPT 2018', ?, ?)
        """,
        release,
        node,
        subject,
        parent,
        type,
        name,
        status,
        order);
  }
}
