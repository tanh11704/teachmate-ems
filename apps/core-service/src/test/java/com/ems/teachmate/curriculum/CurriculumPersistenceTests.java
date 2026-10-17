package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.curriculum.application.port.out.CurriculumStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumVersionConflictException;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumException;
import com.ems.teachmate.curriculum.domain.model.Curriculum;
import com.ems.teachmate.curriculum.domain.model.CurriculumItem;
import com.ems.teachmate.curriculum.domain.model.CurriculumItemType;
import com.ems.teachmate.curriculum.domain.model.CurriculumOwnership;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class CurriculumPersistenceTests {
  @Autowired CurriculumStore curricula;
  @Autowired SubjectStore subjects;
  @Autowired JdbcTemplate jdbc;
  @Autowired PlatformTransactionManager transactions;
  private Subject subject;
  private TenantContext tenant;

  @BeforeEach
  void setup() {
    subject =
        write(
            () ->
                subjects.insertIfAbsent(
                    new Subject(UUID.randomUUID(), UUID.randomUUID().toString(), "Test subject")));
    UUID workspace = UUID.randomUUID();
    UUID teacher = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces (id, name, type) VALUES (?, 'Test', 'PERSONAL')",
        workspace);
    jdbc.update(
        "INSERT INTO identity.accounts (id, email) VALUES (?, ?)",
        teacher,
        teacher + "@example.test");
    tenant = new TenantContext(workspace, teacher, "curriculum-test");
  }

  @Test
  void roundTripsMapStructMappingIncludingAllItemFields() {
    Curriculum incoming = platform("math", "v1", "Test curriculum");
    Curriculum stored = write(() -> curricula.insertPlatform(incoming));
    Curriculum loaded = curricula.findPlatformById(stored.id()).orElseThrow();
    assertThatCode(() -> loaded.verifyReplay(incoming)).doesNotThrowAnyException();
    assertThat(loaded.id()).isEqualTo(incoming.id());
    assertThat(loaded.items())
        .extracting(CurriculumItem::type)
        .containsExactly(CurriculumItemType.CHAPTER, CurriculumItemType.LESSON);
    assertThat(subjects.findByCode(subject.code())).contains(subject);
    assertThat(curricula.findPlatformById(UUID.randomUUID())).isEmpty();
  }

  @Test
  void subjectRetryKeepsOriginalIdAndRejectsRenames() {
    Subject retry =
        write(
            () ->
                subjects.insertIfAbsent(
                    new Subject(UUID.randomUUID(), subject.code(), subject.name())));
    assertThat(retry.id()).isEqualTo(subject.id());
    assertThatThrownBy(
            () ->
                write(
                    () ->
                        subjects.insertIfAbsent(
                            new Subject(UUID.randomUUID(), subject.code(), "Changed"))))
        .isInstanceOf(InvalidCurriculumException.class);
    assertThat(subjects.findByCode(subject.code())).contains(subject);
  }

  @Test
  void replayReturnsOriginalIdsAndConflictingContentDoesNotOverwrite() {
    Curriculum original =
        write(() -> curricula.insertPlatform(platform("retry", "v1", "Original")));
    Curriculum replay = write(() -> curricula.insertPlatform(platform("retry", "v1", "Original")));
    assertThat(replay).isEqualTo(original);
    assertThatThrownBy(
            () -> write(() -> curricula.insertPlatform(platform("retry", "v1", "Changed"))))
        .isInstanceOf(CurriculumVersionConflictException.class);
    assertThat(curricula.findPlatformById(original.id())).contains(original);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM curriculum.curriculum_items WHERE curriculum_id = ?",
                Integer.class,
                original.id()))
        .isEqualTo(2);
  }

  @Test
  void teacherCopiesRetainSourceAndSurviveANewPlatformVersion() {
    Curriculum original =
        write(() -> curricula.insertPlatform(platform("versions", "v1", "Original")));
    Curriculum custom = write(() -> curricula.insertTeacher(tenant, copy(original)));
    write(() -> curricula.insertPlatform(platform("versions", "v2", "Next version")));
    Curriculum loaded = curricula.findTeacherById(tenant, custom.id()).orElseThrow();
    assertThat(loaded).isEqualTo(custom);
    assertThat(loaded.sourceCurriculumId()).isEqualTo(original.id());
    assertThat(loaded.items())
        .extracting(CurriculumItem::sourceItemId)
        .containsExactlyInAnyOrderElementsOf(
            original.items().stream().map(CurriculumItem::id).toList());
    assertThat(curricula.findPlatformById(original.id())).contains(original);
  }

  @Test
  void privateReadsAndWritesAreScopedToWorkspaceAndOwner() {
    Curriculum original =
        write(() -> curricula.insertPlatform(platform("private", "v1", "Original")));
    Curriculum custom = write(() -> curricula.insertTeacher(tenant, copy(original)));
    for (TenantContext other :
        List.of(
            new TenantContext(UUID.randomUUID(), tenant.accountId(), "other-workspace"),
            new TenantContext(tenant.tenantId(), UUID.randomUUID(), "other-owner"))) {
      assertThat(curricula.findTeacherById(other, custom.id())).isEmpty();
      assertThatThrownBy(() -> write(() -> curricula.insertTeacher(other, copy(original))))
          .isInstanceOf(CurriculumAccessDeniedException.class);
    }
    assertThat(curricula.findPlatformById(custom.id())).isEmpty();
    assertThat(curricula.findTeacherById(tenant, original.id())).isEmpty();
    assertThatThrownBy(() -> write(() -> curricula.insertTeacher(tenant, original)))
        .isInstanceOf(CurriculumAccessDeniedException.class);
    assertThatThrownBy(() -> write(() -> curricula.insertPlatform(custom)))
        .isInstanceOf(CurriculumAccessDeniedException.class);
  }

  @Test
  void deniesPrivateSourcesOutsideTheCallerScope() {
    Curriculum original =
        write(() -> curricula.insertPlatform(platform("origin", "v1", "Original")));
    Curriculum custom = write(() -> curricula.insertTeacher(tenant, copy(original)));
    UUID workspace = UUID.randomUUID();
    UUID owner = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces (id, name, type) VALUES (?, 'Test', 'PERSONAL')",
        workspace);
    jdbc.update(
        "INSERT INTO identity.accounts (id, email) VALUES (?, ?)", owner, owner + "@example.test");
    TenantContext other = new TenantContext(workspace, owner, "other");
    Curriculum candidate = copy(custom);
    Curriculum crossTenant =
        new Curriculum(
            candidate.id(),
            candidate.subjectId(),
            candidate.code(),
            candidate.name(),
            candidate.gradeLevel(),
            candidate.version(),
            CurriculumOwnership.TEACHER,
            workspace,
            owner,
            custom.id(),
            candidate.author(),
            candidate.source(),
            candidate.items());
    assertThatThrownBy(() -> write(() -> curricula.insertTeacher(other, crossTenant)))
        .isInstanceOf(CurriculumAccessDeniedException.class);
    assertThat(curricula.findTeacherById(other, candidate.id())).isEmpty();
  }

  @Test
  void rejectsItemOriginsOutsideTheDeclaredSourceCurriculum() {
    Curriculum original = write(() -> curricula.insertPlatform(platform("source-a", "v1", "A")));
    Curriculum unrelated = write(() -> curricula.insertPlatform(platform("source-b", "v1", "B")));
    Curriculum candidate = copy(original);
    CurriculumItem item = candidate.items().get(0);
    List<CurriculumItem> items = new ArrayList<>(candidate.items());
    items.set(
        0,
        new CurriculumItem(
            item.id(),
            item.curriculumId(),
            item.parentId(),
            item.type(),
            item.code(),
            item.name(),
            item.position(),
            unrelated.items().get(0).id()));
    Curriculum invalid = withItems(candidate, items);
    assertThatThrownBy(() -> write(() -> curricula.insertTeacher(tenant, invalid)))
        .isInstanceOf(CurriculumAccessDeniedException.class);
  }

  @Test
  void rollsBackTheCurriculumAndChaptersWhenALessonInsertFails() {
    Curriculum candidate = platform("rollback", "v1", "Original");
    CurriculumItem lesson = candidate.items().get(0);
    List<CurriculumItem> items = new ArrayList<>(candidate.items());
    items.set(
        0,
        new CurriculumItem(
            lesson.id(),
            lesson.curriculumId(),
            lesson.parentId(),
            lesson.type(),
            lesson.code(),
            "x".repeat(256),
            lesson.position(),
            null));
    Curriculum invalid = withItems(candidate, items);
    assertThatThrownBy(() -> write(() -> curricula.insertPlatform(invalid)))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThat(curricula.findPlatformById(candidate.id())).isEmpty();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM curriculum.curriculum_items WHERE curriculum_id = ?",
                Integer.class,
                candidate.id()))
        .isZero();
  }

  @Test
  void concurrentIdenticalRetriesReturnOneCompleteTree() throws Exception {
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch start = new CountDownLatch(1);
    List<Future<Curriculum>> results = new ArrayList<>();
    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      for (int attempt = 0; attempt < 2; attempt++) {
        results.add(
            executor.submit(
                () -> {
                  ready.countDown();
                  if (!start.await(10, TimeUnit.SECONDS))
                    throw new IllegalStateException("Test barrier timed out");
                  return write(
                      () -> curricula.insertPlatform(platform("concurrent", "v1", "Original")));
                }));
      }
      assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
      start.countDown();
      Curriculum first = results.get(0).get(15, TimeUnit.SECONDS);
      Curriculum second = results.get(1).get(15, TimeUnit.SECONDS);
      assertThat(first).isEqualTo(second);
      assertThat(first.items()).hasSize(2);
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM curriculum.curricula WHERE subject_id = ?",
                  Integer.class,
                  subject.id()))
          .isEqualTo(1);
    } finally {
      start.countDown();
    }
  }

  @Test
  void writesRequireTheApplicationTransaction() {
    assertThatThrownBy(() -> curricula.insertPlatform(platform("no-transaction", "v1", "Test")))
        .isInstanceOf(IllegalTransactionStateException.class);
  }

  private Curriculum platform(String code, String version, String name) {
    UUID id = UUID.randomUUID();
    UUID chapter = UUID.randomUUID();
    List<CurriculumItem> items =
        List.of(
            new CurriculumItem(
                UUID.randomUUID(),
                id,
                chapter,
                CurriculumItemType.LESSON,
                "derivative",
                "Đạo hàm",
                1,
                null),
            new CurriculumItem(
                chapter, id, null, CurriculumItemType.CHAPTER, "functions", "Hàm số", 1, null));
    return new Curriculum(
        id,
        subject.id(),
        subject.code() + "-" + code,
        name,
        "12",
        version,
        CurriculumOwnership.PLATFORM,
        null,
        null,
        null,
        "Test author",
        "Test source",
        items);
  }

  private Curriculum copy(Curriculum source) {
    UUID id = UUID.randomUUID();
    CurriculumItem chapter =
        source.items().stream()
            .filter(item -> item.type() == CurriculumItemType.CHAPTER)
            .findFirst()
            .orElseThrow();
    CurriculumItem lesson =
        source.items().stream()
            .filter(item -> item.type() == CurriculumItemType.LESSON)
            .findFirst()
            .orElseThrow();
    UUID newChapter = UUID.randomUUID();
    return new Curriculum(
        id,
        source.subjectId(),
        source.code(),
        source.name(),
        source.gradeLevel(),
        source.version(),
        CurriculumOwnership.TEACHER,
        tenant.tenantId(),
        tenant.accountId(),
        source.id(),
        "Test teacher",
        source.source(),
        List.of(
            new CurriculumItem(
                newChapter,
                id,
                null,
                CurriculumItemType.CHAPTER,
                chapter.code(),
                chapter.name(),
                chapter.position(),
                chapter.id()),
            new CurriculumItem(
                UUID.randomUUID(),
                id,
                newChapter,
                CurriculumItemType.LESSON,
                lesson.code(),
                lesson.name(),
                lesson.position(),
                lesson.id())));
  }

  private Curriculum withItems(Curriculum source, List<CurriculumItem> items) {
    return new Curriculum(
        source.id(),
        source.subjectId(),
        source.code(),
        source.name(),
        source.gradeLevel(),
        source.version(),
        source.ownership(),
        source.workspaceId(),
        source.ownerAccountId(),
        source.sourceCurriculumId(),
        source.author(),
        source.source(),
        items);
  }

  private <T> T write(Supplier<T> action) {
    return new TransactionTemplate(transactions).execute(status -> action.get());
  }
}
