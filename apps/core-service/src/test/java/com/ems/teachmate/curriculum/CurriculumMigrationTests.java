package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TestcontainersConfiguration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class CurriculumMigrationTests {
  private static final String INSERT_CURRICULUM =
      """
      INSERT INTO curriculum.curricula
        (id, subject_id, code, name, grade_level, version, ownership,
         workspace_id, owner_account_id, source_curriculum_id, author, source)
      VALUES (?, ?, ?, 'Test curriculum', '12', ?, ?, ?, ?, ?, 'Test author', 'Test source')
      """;

  @Autowired JdbcTemplate jdbc;
  @Autowired Flyway flyway;
  @Autowired PlatformTransactionManager transactions;
  private UUID subject;

  @BeforeEach
  void createSubject() {
    subject = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO curriculum.subjects VALUES (?, ?, 'Test subject')",
        subject,
        subject.toString());
  }

  @Test
  void keepsVersionsAndTeacherCopiesWhenMigrationIsRetried() {
    UUID original = UUID.randomUUID();
    UUID next = UUID.randomUUID();
    UUID custom = UUID.randomUUID();
    UUID workspace = UUID.randomUUID();
    UUID teacher = UUID.randomUUID();
    String code = UUID.randomUUID().toString();
    jdbc.update(
        "INSERT INTO organization.workspaces (id, name, type) VALUES (?, 'Test', 'PERSONAL')",
        workspace);
    jdbc.update(
        "INSERT INTO identity.accounts (id, email) VALUES (?, ?)",
        teacher,
        teacher + "@example.test");
    insert(original, code, "v1", null, null, null);
    insert(next, code, "v2", null, null, null);
    insert(custom, code, "v1", workspace, teacher, original);
    UUID chapter = UUID.randomUUID();
    item(original, chapter, null, "CHAPTER", "c", 1, null);
    item(custom, UUID.randomUUID(), null, "CHAPTER", "c", 1, chapter);
    assertThat(flyway.migrate().migrationsExecuted).isZero();
    assertThat(flyway.validateWithResult().validationSuccessful).isTrue();
    assertThat(
            jdbc.queryForList(
                "SELECT id FROM curriculum.curricula WHERE subject_id = ?", UUID.class, subject))
        .containsExactlyInAnyOrder(original, next, custom);
    assertThat(
            jdbc.queryForObject(
                "SELECT source_curriculum_id FROM curriculum.curricula WHERE id = ?",
                UUID.class,
                custom))
        .isEqualTo(original);
    assertThatThrownBy(() -> jdbc.update("DELETE FROM curriculum.curricula WHERE id = ?", original))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void rejectsDuplicateVersionAndInvalidOwnership() {
    UUID id = UUID.randomUUID();
    String code = UUID.randomUUID().toString();
    insert(id, code, "v1", null, null, null);
    assertThatThrownBy(() -> insert(UUID.randomUUID(), code, "v1", null, null, null))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> insert(UUID.randomUUID(), code, "v2", null, UUID.randomUUID(), null))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("ck_curricula_ownership");
    UUID workspace = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces (id, name, type) VALUES (?, 'Test', 'PERSONAL')",
        workspace);
    assertThatThrownBy(() -> insert(UUID.randomUUID(), code, "v2", workspace, null, null))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(
            () -> jdbc.update("UPDATE curriculum.curricula SET author = ' ' WHERE id = ?", id))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE curriculum.curricula SET published_at = now() WHERE id = ?", id))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void enforcesChapterLessonShapeAndSameCurriculumParent() {
    UUID id = UUID.randomUUID();
    insert(id, id.toString(), "v1", null, null, null);
    UUID chapter = UUID.randomUUID();
    UUID lesson = UUID.randomUUID();
    item(id, chapter, null, "CHAPTER", "c", 1, null);
    item(id, lesson, chapter, "LESSON", "l", 1, null);
    UUID other = UUID.randomUUID();
    insert(other, other.toString(), "v1", null, null, null);
    for (String type : List.of("CHAPTER", "UNKNOWN")) {
      assertThatThrownBy(() -> item(id, UUID.randomUUID(), chapter, type, "bad", 2, null))
          .isInstanceOf(DataIntegrityViolationException.class);
    }
    assertThatThrownBy(() -> item(id, UUID.randomUUID(), null, "LESSON", "bad", 2, null))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> item(id, UUID.randomUUID(), lesson, "LESSON", "bad", 2, null))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> item(other, UUID.randomUUID(), chapter, "LESSON", "bad", 1, null))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> item(id, UUID.randomUUID(), null, "CHAPTER", "c", 2, null))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> item(id, UUID.randomUUID(), null, "CHAPTER", "other", 1, null))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> item(id, UUID.randomUUID(), chapter, "LESSON", "other", 1, null))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void rollsBackTheWholeTreeWhenAnItemFails() {
    UUID id = UUID.randomUUID();
    assertThatThrownBy(
            () ->
                new TransactionTemplate(transactions)
                    .executeWithoutResult(
                        status -> {
                          insert(id, id.toString(), "v1", null, null, null);
                          item(id, UUID.randomUUID(), null, "CHAPTER", "c", 1, null);
                          item(id, UUID.randomUUID(), null, "CHAPTER", "other", 1, null);
                        }))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM curriculum.curricula WHERE id = ?", Integer.class, id))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM curriculum.curriculum_items WHERE curriculum_id = ?",
                Integer.class,
                id))
        .isZero();
  }

  @Test
  void concurrentRetriesCannotCreateTwoVersions() throws Exception {
    String code = UUID.randomUUID().toString();
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch start = new CountDownLatch(1);
    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      List<Future<Integer>> results = new java.util.ArrayList<>();
      for (int attempt = 0; attempt < 2; attempt++) {
        results.add(
            executor.submit(
                () -> {
                  ready.countDown();
                  if (!start.await(10, TimeUnit.SECONDS))
                    throw new IllegalStateException("Test barrier timed out");
                  return new TransactionTemplate(transactions)
                      .execute(
                          status ->
                              jdbc.update(
                                  INSERT_CURRICULUM
                                      + " ON CONFLICT ON CONSTRAINT uq_curricula_scope_version DO NOTHING",
                                  UUID.randomUUID(),
                                  subject,
                                  code,
                                  "v1",
                                  "PLATFORM",
                                  null,
                                  null,
                                  null));
                }));
      }
      assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
      start.countDown();
      assertThat(
              results.get(0).get(10, TimeUnit.SECONDS) + results.get(1).get(10, TimeUnit.SECONDS))
          .isEqualTo(1);
    } finally {
      start.countDown();
    }
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM curriculum.curricula WHERE subject_id = ?",
                Integer.class,
                subject))
        .isEqualTo(1);
  }

  private void insert(
      UUID id, String code, String version, UUID workspace, UUID teacher, UUID source) {
    jdbc.update(
        INSERT_CURRICULUM,
        id,
        subject,
        code,
        version,
        workspace == null ? "PLATFORM" : "TEACHER",
        workspace,
        teacher,
        source);
  }

  private void item(
      UUID curriculum, UUID id, UUID parent, String type, String code, int position, UUID source) {
    jdbc.update(
        """
        INSERT INTO curriculum.curriculum_items
          (id, curriculum_id, parent_id, type, code, name, position, source_item_id)
        VALUES (?, ?, ?, ?, ?, 'Test item', ?, ?)
        """,
        id,
        curriculum,
        parent,
        type,
        code,
        position,
        source);
  }
}
