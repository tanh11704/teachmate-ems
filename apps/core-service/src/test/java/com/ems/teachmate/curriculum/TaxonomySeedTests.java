package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ems.teachmate.TeachMateApplication;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.service.TaxonomySeedService;
import com.ems.teachmate.curriculum.domain.model.PlatformWorkspace;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.infrastructure.seed.TaxonomySeedRunner;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class TaxonomySeedTests {
  private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
  private static ConfigurableApplicationContext context;
  private static JdbcTemplate jdbc;
  private static TaxonomySeedRunner runner;
  @TempDir Path temporary;

  @BeforeAll
  static void start() {
    POSTGRES.start();
    context =
        new SpringApplicationBuilder(TeachMateApplication.class)
            .profiles("test")
            .run(
                "--server.port=0",
                "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                "--spring.datasource.username=" + POSTGRES.getUsername(),
                "--spring.datasource.password=" + POSTGRES.getPassword());
    jdbc = context.getBean(JdbcTemplate.class);
    runner =
        new TaxonomySeedRunner(
            context.getBean(TaxonomySeedService.class), context.getBean(ObjectMapper.class));
  }

  @AfterAll
  static void stop() {
    if (context != null) context.close();
    POSTGRES.stop();
  }

  @BeforeEach
  void cleanDraft() {
    jdbc.update("DELETE FROM curriculum.taxonomy_seed_entries");
    for (String table : List.of("concepts", "topics", "subjects"))
      jdbc.update(
          "DELETE FROM curriculum." + table + " WHERE workspace_id = ?", PlatformWorkspace.ID);
  }

  @Test
  void repeatsWithoutChangingDraftProvenanceOrTeacherDataAndNeverPublishes() throws Exception {
    UUID teacher = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces (id, name, type) VALUES (?, 'Test teacher', 'PERSONAL')",
        teacher);
    Subject privateSubject =
        Subject.create(
            teacher,
            "Fixture",
            "Lớp 12",
            "GDPT 2018",
            PlatformWorkspace.SYSTEM_ACCOUNT_ID,
            Instant.now());
    context
        .getBean(SubjectStore.class)
        .create(
            new TenantContext(teacher, PlatformWorkspace.SYSTEM_ACCOUNT_ID, "test"),
            privateSubject);
    List<String> before = rows("subjects");
    seed();
    List<String> subjects = rows("subjects");
    List<String> topics = rows("topics");
    List<String> concepts = rows("concepts");
    List<Map<String, Object>> entries = entries();
    seed();
    assertThat(rows("subjects")).isEqualTo(subjects).containsAll(before);
    assertThat(rows("topics")).isEqualTo(topics).hasSize(4);
    assertThat(rows("concepts")).isEqualTo(concepts).hasSize(3);
    assertThat(entries()).isEqualTo(entries).hasSize(8);
    assertThat(entries)
        .allSatisfy(
            entry ->
                assertThat(entry)
                    .containsEntry("source", "TeachMate test fixture")
                    .containsEntry("author", "Test Content")
                    .containsEntry("seed_version", 1)
                    .doesNotContainValue(null));
    assertThat(count("change_log")).isEqualTo(8);
    assertThat(jdbc.queryForList("SELECT DISTINCT actor_id FROM curriculum.change_log", UUID.class))
        .containsExactly(PlatformWorkspace.SYSTEM_ACCOUNT_ID);
    assertThat(
            jdbc.queryForList(
                "SELECT sort_order FROM curriculum.concepts ORDER BY name", Integer.class))
        .containsExactly(0, 0, 1);
    assertThat(count("taxonomy_releases")).isZero();
    assertThat(count("taxonomy_release_nodes")).isZero();
  }

  @Test
  void preservesAdminEditsAndAdoptsCaseInsensitiveSiblingsWithoutNewHistory() throws Exception {
    seed();
    List<Map<String, Object>> original = entries();
    for (String table : List.of("subjects", "topics", "concepts"))
      jdbc.update(
          "UPDATE curriculum." + table + " SET name = upper(name) WHERE workspace_id = ?",
          PlatformWorkspace.ID);
    List<String> subjects = rows("subjects");
    List<String> topics = rows("topics");
    List<String> concepts = rows("concepts");
    seed();
    assertThat(entries()).isEqualTo(original);
    jdbc.update("DELETE FROM curriculum.taxonomy_seed_entries");
    seed();
    assertThat(entries().stream().map(entry -> entry.get("node_id")).toList())
        .isEqualTo(original.stream().map(entry -> entry.get("node_id")).toList());
    assertThat(rows("subjects")).isEqualTo(subjects);
    assertThat(rows("topics")).isEqualTo(topics);
    assertThat(rows("concepts")).isEqualTo(concepts);
    assertThat(count("change_log")).isEqualTo(8);
  }

  @ParameterizedTest
  @ValueSource(strings = {"subject", "chapter", "lesson", "concept"})
  void neverRecreatesDeletedNodesAndSkipsDescendants(String kind) throws Exception {
    seed();
    if (kind.equals("subject")) {
      for (String table : List.of("concepts", "topics", "subjects"))
        jdbc.update(
            "DELETE FROM curriculum." + table + " WHERE workspace_id = ?", PlatformWorkspace.ID);
    } else if (kind.equals("chapter")) {
      jdbc.update("DELETE FROM curriculum.topics WHERE id = ?", id("fixture/c2"));
    } else if (kind.equals("lesson")) {
      jdbc.update("DELETE FROM curriculum.concepts WHERE topic_id = ?", id("fixture/c1/b1"));
      jdbc.update("DELETE FROM curriculum.topics WHERE id = ?", id("fixture/c1/b1"));
    } else jdbc.update("DELETE FROM curriculum.concepts WHERE id = ?", id("fixture/c1/b1/k1"));
    List<String> subjects = rows("subjects");
    List<String> topics = rows("topics");
    List<String> concepts = rows("concepts");
    Logger logger = (Logger) LoggerFactory.getLogger(TaxonomySeedService.class);
    ListAppender<ILoggingEvent> logs = new ListAppender<>();
    logs.start();
    logger.addAppender(logs);
    try {
      seed();
      if (!kind.equals("concept"))
        assertThat(logs.list)
            .anySatisfy(event -> assertThat(event.getLevel()).isEqualTo(Level.WARN));
    } finally {
      logger.detachAppender(logs);
      logs.stop();
    }
    assertThat(rows("subjects")).isEqualTo(subjects);
    assertThat(rows("topics")).isEqualTo(topics);
    assertThat(rows("concepts")).isEqualTo(concepts);
    assertThat(entries()).hasSize(8);
  }

  @Test
  void addsOnlyNewKeyAndRollsBackTheWholeFileOnFailure() throws Exception {
    seed();
    addConcept("Admin knowledge", 9);
    String fixture = fixture();
    seedText(
        fixture.replaceFirst(
            "\"concepts\": \\[",
            "\"concepts\": [{\"key\":\"fixture/new\",\"name\":\"New knowledge\"},"));
    assertThat(entries()).hasSize(9);
    assertThat(count("concepts")).isEqualTo(5);
    assertThat(
            jdbc.queryForList(
                "SELECT sort_order FROM curriculum.concepts WHERE name IN ('Admin knowledge', 'New knowledge') ORDER BY name",
                Integer.class))
        .containsExactly(9, 10);
    assertThat(count("change_log")).isEqualTo(9);
    List<Map<String, Object>> before = entries();
    String invalid =
        fixture.replaceFirst(
            "\"concepts\": \\[",
            "\"concepts\": [{\"key\":\"fixture/rollback\",\"name\":\"Rollback\"},{\"key\":\"fixture/invalid\",\"name\":\" \"},");
    assertThatThrownBy(() -> seedText(invalid)).isInstanceOf(RuntimeException.class);
    assertThat(entries()).isEqualTo(before);
    assertThat(count("concepts")).isEqualTo(5);
    assertThat(count("change_log")).isEqualTo(9);
  }

  @ParameterizedTest
  @ValueSource(strings = {"subject", "archivedConcept", "activeConcept"})
  void respectsArchivedMatchesAndPrefersActiveConcepts(String kind) throws Exception {
    seed();
    UUID expected = id("fixture/c1/b1/k1");
    String table = kind.equals("subject") ? "subjects" : "concepts";
    jdbc.update(
        "UPDATE curriculum." + table + " SET status = 'ARCHIVED' WHERE workspace_id = ?",
        PlatformWorkspace.ID);
    if (kind.equals("activeConcept")) expected = addConcept("KNOWLEDGE ONE", 7);
    List<String> before = rows(table);
    jdbc.update("DELETE FROM curriculum.taxonomy_seed_entries");
    seed();
    assertThat(rows(table)).isEqualTo(before);
    if (kind.equals("subject")) assertThat(entries()).isEmpty();
    else assertThat(id("fixture/c1/b1/k1")).isEqualTo(expected);
    assertThat(count("change_log")).isEqualTo(8);
  }

  @Test
  void waitsForSubjectLockAndSkipsAnArchivedSubject() throws Exception {
    seed();
    TransactionTemplate transaction =
        new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
    CountDownLatch locked = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    try (ExecutorService workers = Executors.newFixedThreadPool(2)) {
      Future<?> admin =
          workers.submit(
              () ->
                  transaction.executeWithoutResult(
                      status -> {
                        jdbc.queryForObject(
                            "SELECT id FROM curriculum.subjects WHERE id = ? FOR UPDATE",
                            UUID.class,
                            id("fixture"));
                        locked.countDown();
                        try {
                          assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
                        } catch (InterruptedException error) {
                          throw new AssertionError(error);
                        }
                        jdbc.update(
                            "UPDATE curriculum.subjects SET status = 'ARCHIVED' WHERE id = ?",
                            id("fixture"));
                      }));
      assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
      Future<?> seeding =
          workers.submit(
              () -> {
                seed();
                return null;
              });
      try {
        assertThatThrownBy(() -> seeding.get(300, TimeUnit.MILLISECONDS))
            .isInstanceOf(TimeoutException.class);
      } finally {
        release.countDown();
      }
      admin.get(10, TimeUnit.SECONDS);
      seeding.get(10, TimeUnit.SECONDS);
    }
    assertThat(entries()).hasSize(8);
    assertThat(count("change_log")).isEqualTo(8);
  }

  @Test
  void runnerIsAbsentByDefaultOrWhenDisabledAndAvailableWhenEnabled() {
    assertThat(context.getBeansOfType(TaxonomySeedRunner.class)).isEmpty();
    TaxonomySeedService service = mock(TaxonomySeedService.class);
    ApplicationContextRunner factory =
        new ApplicationContextRunner()
            .withBean(TaxonomySeedService.class, () -> service)
            .withBean(ObjectMapper.class, () -> JsonMapper.builder().build())
            .withUserConfiguration(TaxonomySeedRunner.class);
    factory.run(test -> assertThat(test).doesNotHaveBean(TaxonomySeedRunner.class));
    factory
        .withPropertyValues("teachmate.curriculum.taxonomy-seed.enabled=false")
        .run(test -> assertThat(test).doesNotHaveBean(TaxonomySeedRunner.class));
    verifyNoInteractions(service);
    factory
        .withPropertyValues("teachmate.curriculum.taxonomy-seed.enabled=true")
        .run(test -> assertThat(test).hasSingleBean(TaxonomySeedRunner.class));
  }

  private static void seed() throws Exception {
    runner.seed(new ClassPathResource("seed-fixtures/taxonomy.json"));
  }

  private static String fixture() throws Exception {
    return new ClassPathResource("seed-fixtures/taxonomy.json")
        .getContentAsString(StandardCharsets.UTF_8);
  }

  private void seedText(String text) throws Exception {
    Path file = temporary.resolve("seed.json");
    Files.writeString(file, text);
    runner.seed(new FileSystemResource(file));
  }

  private static UUID id(String key) {
    return jdbc.queryForObject(
        "SELECT node_id FROM curriculum.taxonomy_seed_entries WHERE key = ?", UUID.class, key);
  }

  private static List<Map<String, Object>> entries() {
    return jdbc.queryForList("SELECT * FROM curriculum.taxonomy_seed_entries ORDER BY key");
  }

  private static List<String> rows(String table) {
    return jdbc.queryForList(
        "SELECT to_jsonb(t)::text FROM curriculum." + table + " t ORDER BY id", String.class);
  }

  private static int count(String table) {
    return jdbc.queryForObject("SELECT count(*) FROM curriculum." + table, Integer.class);
  }

  private static UUID addConcept(String name, int order) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO curriculum.concepts (id, workspace_id, subject_id, topic_id, name, sort_order, created_by) SELECT ?, workspace_id, subject_id, topic_id, ?, ?, created_by FROM curriculum.concepts WHERE id = ?",
        id,
        name,
        order,
        id("fixture/c1/b1/k1"));
    return id;
  }
}
