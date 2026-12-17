package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.ems.teachmate.curriculum.application.command.CreateConceptCommand;
import com.ems.teachmate.curriculum.application.command.CreateTopicCommand;
import com.ems.teachmate.curriculum.application.command.ReorderConceptsCommand;
import com.ems.teachmate.curriculum.application.command.ReorderTopicsCommand;
import com.ems.teachmate.curriculum.application.command.UpdateConceptCommand;
import com.ems.teachmate.curriculum.application.command.UpdateTopicCommand;
import com.ems.teachmate.curriculum.application.port.in.ConceptPrerequisiteUseCase;
import com.ems.teachmate.curriculum.application.port.in.ConceptReferenceUseCase;
import com.ems.teachmate.curriculum.application.port.in.ConceptUseCase;
import com.ems.teachmate.curriculum.application.port.in.SubjectUseCase;
import com.ems.teachmate.curriculum.application.port.in.TopicUseCase;
import com.ems.teachmate.curriculum.application.port.out.ConceptStore;
import com.ems.teachmate.curriculum.application.port.out.CurriculumChangeStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.port.out.TopicStore;
import com.ems.teachmate.curriculum.application.query.ConceptReference;
import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.ConceptStatus;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class ConceptConcurrencyTests extends CurriculumPersistenceTestSupport {
  @Autowired ConceptUseCase service;
  @Autowired ConceptPrerequisiteUseCase prerequisites;
  @Autowired ConceptReferenceUseCase references;
  @Autowired TopicUseCase topicService;
  @Autowired SubjectUseCase subjectService;
  @Autowired ConceptStore concepts;
  @Autowired CurriculumChangeStore changes;
  @Autowired SubjectStore subjects;
  @Autowired TopicStore topics;
  @Autowired PlatformTransactionManager transactionManager;
  @MockitoBean RbacStore rbac;
  private TenantContext teacher;
  private Topic chapter;
  private Topic lesson;
  private UUID firstId;
  private UUID secondId;
  private TransactionTemplate transactions;

  @BeforeEach
  void createConcepts() {
    teacher = newTeacherWorkspace();
    when(rbac.hasEffectivePermission(teacher.accountId(), teacher.tenantId(), "CONTENT_AUTHOR"))
        .thenReturn(true);
    Subject subject =
        subjects.create(
            teacher,
            Subject.create(teacher.tenantId(), "Toán", "Lớp 10", null, teacher.accountId(), NOW));
    chapter =
        topics.create(
            teacher, Topic.createChapter(subject, "Chương 1", 0, teacher.accountId(), NOW));
    lesson =
        topics.create(teacher, Topic.createLesson(chapter, "Bài 1", 0, teacher.accountId(), NOW));
    firstId = service.create(new CreateConceptCommand(teacher, lesson.id(), "Mệnh đề", null)).id();
    secondId =
        service.create(new CreateConceptCommand(teacher, lesson.id(), "Phủ định", null)).id();
    transactions = new TransactionTemplate(transactionManager);
  }

  @Test
  void selectableReferencesRequireTheCallersTransactionToHoldTheirLocks() {
    when(rbac.hasEffectivePermission(teacher.accountId(), teacher.tenantId(), "CONTENT_READ"))
        .thenReturn(true);

    assertThatThrownBy(() -> references.selectable(teacher, List.of(firstId)))
        .isInstanceOf(IllegalTransactionStateException.class);
    List<ConceptReference> selected =
        transactions.execute(status -> references.selectable(teacher, List.of(firstId)));
    assertThat(selected).extracting(ConceptReference::conceptId).containsExactly(firstId);
  }

  @ParameterizedTest
  @ValueSource(strings = {"rename", "archive", "restore", "reorder", "delete"})
  void waitingWritersUseTheStateCommittedByArchive(String operation) throws Exception {
    List<Object> results =
        whileSubjectLocked(() -> service.archive(teacher, firstId), List.of(operation));
    if (operation.equals("rename"))
      assertThat(results.getFirst()).isEqualTo(CurriculumErrorCode.CONCEPT_ARCHIVED);
    List<String> expected =
        switch (operation) {
          case "restore" -> List.of("RESTORED", "ARCHIVED", "CREATED");
          case "delete" -> List.of("DELETED", "ARCHIVED", "CREATED");
          default -> List.of("ARCHIVED", "CREATED");
        };
    assertThat(changes.findByNode(teacher, firstId, 0, 20).items())
        .extracting(change -> change.action().name())
        .containsExactlyElementsOf(expected);
    if (operation.equals("delete")) assertThat(concepts.findById(teacher, firstId)).isEmpty();
    else {
      Concept stored = concepts.findById(teacher, firstId).orElseThrow();
      assertThat(stored.status())
          .isEqualTo(operation.equals("restore") ? ConceptStatus.ACTIVE : ConceptStatus.ARCHIVED);
      assertThat(stored.name()).isEqualTo("Mệnh đề");
      if (operation.equals("reorder")) assertThat(stored.sortOrder()).isEqualTo(1);
    }
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "createChapter",
        "createLesson",
        "renameChapter",
        "reorderChapters",
        "deleteChapter",
        "createConcept",
        "rename",
        "archive",
        "restore",
        "reorder",
        "delete",
        "addPrerequisite",
        "removePrerequisite"
      })
  void treeWritesWaitingOnSubjectArchiveAreRejected(String operation) throws Exception {
    UUID subjectId = lesson.subjectId();
    boolean existingPrerequisite = operation.equals("removePrerequisite");
    if (existingPrerequisite) prerequisites.add(teacher, firstId, secondId, null);
    List<Object> results =
        whileSubjectLocked(() -> subjectService.archive(teacher, subjectId), List.of(operation));

    assertThat(results.getFirst()).isEqualTo(CurriculumErrorCode.SUBJECT_ARCHIVED);
    assertThat(changes.findBySubject(teacher, subjectId, 0, 1).items().getFirst().action().name())
        .isEqualTo("ARCHIVED");
    assertThat(concepts.findById(teacher, firstId).orElseThrow().name()).isEqualTo("Mệnh đề");
    assertThat(concepts.findByLesson(teacher, lesson.id())).hasSize(2);
    assertThat(topics.findChildren(teacher, subjectId, null)).containsExactly(chapter);
    assertThat(topics.findChildren(teacher, subjectId, chapter.id())).containsExactly(lesson);
    assertThat(prerequisites.direct(teacher, firstId).prerequisites())
        .hasSize(existingPrerequisite ? 1 : 0);
  }

  @Test
  void conceptUpdateQueuedBehindReorderDoesNotDeadlock() throws Exception {
    // Reorder queues first: if update locked its concept before the subject, it would hold the row
    // reorder needs while waiting for the subject reorder owns.
    whileSubjectLocked(() -> null, List.of("reorder", "rename"));

    Concept stored = concepts.findById(teacher, firstId).orElseThrow();
    assertThat(stored.name()).isEqualTo("Tên mới");
    assertThat(stored.sortOrder()).isEqualTo(1);
  }

  @Test
  void lockingQueriesHideConceptsAndLessonsFromOtherWorkspaces() {
    TenantContext other = newTeacherWorkspace();
    transactions.executeWithoutResult(
        status -> {
          assertThat(concepts.findForUpdate(other, firstId)).isEmpty();
          assertThat(concepts.findByLessonForUpdate(other, lesson.id())).isEmpty();
          assertThat(subjects.findForUpdateByTopic(other, lesson.id())).isEmpty();
          assertThat(subjects.findForUpdateByConcept(other, firstId)).isEmpty();
          assertThat(subjects.findForUpdateByTopic(teacher, lesson.id()))
              .map(Subject::id)
              .contains(lesson.subjectId());
          assertThat(subjects.findForUpdateByConcept(teacher, firstId))
              .map(Subject::id)
              .contains(lesson.subjectId());
        });
  }

  /**
   * Queues each operation behind a transaction holding the subject lock, one at a time so their
   * wait order is fixed, then lets the holder finish with {@code holderWrite}.
   */
  @Test
  void archiveWaitsUntilTheTransactionMappingASelectableConceptEnds() throws Exception {
    when(rbac.hasEffectivePermission(teacher.accountId(), teacher.tenantId(), "CONTENT_READ"))
        .thenReturn(true);
    CompletableFuture<List<ConceptReference>> selected = new CompletableFuture<>();
    CompletableFuture<Void> release = new CompletableFuture<>();
    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      Future<?> mapping =
          executor.submit(
              () ->
                  transactions.executeWithoutResult(
                      status -> {
                        selected.complete(references.selectable(teacher, List.of(firstId)));
                        release.join();
                      }));
      Future<Object> archive;
      try {
        assertThat(selected.get(10, TimeUnit.SECONDS)).hasSize(1);
        CompletableFuture<Integer> started = new CompletableFuture<>();
        archive = executor.submit(() -> writeInTransaction("archive", started));
        awaitDatabaseLock(started.get(10, TimeUnit.SECONDS));
      } finally {
        release.complete(null);
      }
      mapping.get(10, TimeUnit.SECONDS);
      archive.get(10, TimeUnit.SECONDS);
    }
    assertThat(concepts.findById(teacher, firstId).orElseThrow().status())
        .isEqualTo(ConceptStatus.ARCHIVED);
  }

  private List<Object> whileSubjectLocked(Supplier<Object> holderWrite, List<String> operations)
      throws Exception {
    CompletableFuture<Void> locked = new CompletableFuture<>();
    CompletableFuture<Void> release = new CompletableFuture<>();
    try (ExecutorService executor = Executors.newFixedThreadPool(operations.size() + 1)) {
      Future<?> holder =
          executor.submit(
              () ->
                  transactions.execute(
                      status -> {
                        subjects.findForUpdate(teacher, lesson.subjectId()).orElseThrow();
                        locked.complete(null);
                        release.join();
                        return holderWrite.get();
                      }));
      List<Future<Object>> waiting = new ArrayList<>();
      try {
        locked.get(10, TimeUnit.SECONDS);
        for (String operation : operations) {
          CompletableFuture<Integer> started = new CompletableFuture<>();
          waiting.add(executor.submit(() -> writeInTransaction(operation, started)));
          awaitDatabaseLock(started.get(10, TimeUnit.SECONDS));
        }
      } finally {
        release.complete(null);
      }
      holder.get(10, TimeUnit.SECONDS);
      List<Object> results = new ArrayList<>();
      for (Future<Object> result : waiting) results.add(result.get(10, TimeUnit.SECONDS));
      return results;
    }
  }

  private Object writeInTransaction(String operation, CompletableFuture<Integer> started) {
    try {
      return transactions.execute(
          status -> {
            // Keep the subject in the persistence context while the write waits for the lock.
            subjects.findById(teacher, lesson.subjectId()).orElseThrow();
            started.complete(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
            return write(operation);
          });
    } catch (CurriculumConflictException conflict) {
      return conflict.errorCode();
    }
  }

  private Object write(String operation) {
    return switch (operation) {
      case "createChapter" ->
          topicService.create(
              new CreateTopicCommand(teacher, lesson.subjectId(), null, "Chương mới"));
      case "createLesson" ->
          topicService.create(
              new CreateTopicCommand(teacher, lesson.subjectId(), chapter.id(), "Bài mới"));
      case "renameChapter" ->
          topicService.update(new UpdateTopicCommand(teacher, chapter.id(), "Tên mới", null));
      case "reorderChapters" ->
          topicService.reorder(
              new ReorderTopicsCommand(teacher, lesson.subjectId(), null, List.of(chapter.id())));
      case "deleteChapter" -> {
        topicService.delete(teacher, chapter.id());
        yield null;
      }
      case "createConcept" ->
          service.create(new CreateConceptCommand(teacher, lesson.id(), "Tập hợp", null));
      case "rename" ->
          service.update(new UpdateConceptCommand(teacher, firstId, "Tên mới", null, null));
      case "archive" -> service.archive(teacher, firstId);
      case "restore" -> service.restore(teacher, firstId);
      case "reorder" ->
          service.reorder(
              new ReorderConceptsCommand(teacher, lesson.id(), List.of(secondId, firstId)));
      case "delete" -> {
        service.delete(teacher, firstId);
        yield null;
      }
      case "addPrerequisite" -> {
        prerequisites.add(teacher, firstId, secondId, null);
        yield null;
      }
      case "removePrerequisite" -> {
        prerequisites.remove(teacher, firstId, secondId);
        yield null;
      }
      default -> throw new AssertionError(operation);
    };
  }

  private void awaitDatabaseLock(int pid) throws InterruptedException {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    while (System.nanoTime() < deadline) {
      Boolean waiting =
          jdbc.queryForObject(
              "SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE pid = ? AND wait_event_type = 'Lock')",
              Boolean.class,
              pid);
      if (Boolean.TRUE.equals(waiting)) return;
      Thread.sleep(20);
    }
    throw new AssertionError("Writer did not wait for the subject row lock");
  }
}
