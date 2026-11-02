package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.ems.teachmate.curriculum.application.command.CreateConceptCommand;
import com.ems.teachmate.curriculum.application.command.ReorderConceptsCommand;
import com.ems.teachmate.curriculum.application.command.UpdateConceptCommand;
import com.ems.teachmate.curriculum.application.port.in.ConceptUseCase;
import com.ems.teachmate.curriculum.application.port.out.ConceptStore;
import com.ems.teachmate.curriculum.application.port.out.CurriculumChangeStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.port.out.TopicStore;
import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.ConceptStatus;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class ConceptConcurrencyTests extends CurriculumPersistenceTestSupport {
  @Autowired ConceptUseCase service;
  @Autowired ConceptStore concepts;
  @Autowired CurriculumChangeStore changes;
  @Autowired SubjectStore subjects;
  @Autowired TopicStore topics;
  @Autowired PlatformTransactionManager transactionManager;
  @MockitoBean RbacStore rbac;
  private TenantContext teacher;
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
    Topic chapter =
        topics.create(
            teacher, Topic.createChapter(subject, "Chương 1", 0, teacher.accountId(), NOW));
    lesson =
        topics.create(teacher, Topic.createLesson(chapter, "Bài 1", 0, teacher.accountId(), NOW));
    firstId = service.create(new CreateConceptCommand(teacher, lesson.id(), "Mệnh đề", null)).id();
    secondId =
        service.create(new CreateConceptCommand(teacher, lesson.id(), "Phủ định", null)).id();
    transactions = new TransactionTemplate(transactionManager);
  }

  @ParameterizedTest
  @ValueSource(strings = {"rename", "archive", "restore", "reorder", "delete"})
  void waitingWritersUseTheStateCommittedByArchive(String operation) throws Exception {
    CompletableFuture<Void> locked = new CompletableFuture<>();
    CompletableFuture<Void> release = new CompletableFuture<>();
    CompletableFuture<Integer> started = new CompletableFuture<>();
    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      Future<?> archiving =
          executor.submit(
              () ->
                  transactions.execute(
                      status -> {
                        concepts.findForUpdate(teacher, firstId).orElseThrow();
                        locked.complete(null);
                        release.join();
                        return service.archive(teacher, firstId);
                      }));
      Future<Object> following;
      try {
        locked.get(10, TimeUnit.SECONDS);
        following =
            executor.submit(
                () -> {
                  try {
                    return transactions.execute(
                        status -> {
                          started.complete(
                              jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                          return write(operation);
                        });
                  } catch (CurriculumConflictException conflict) {
                    return conflict.errorCode();
                  }
                });
        awaitDatabaseLock(started.get(10, TimeUnit.SECONDS));
      } finally {
        release.complete(null);
      }
      archiving.get(10, TimeUnit.SECONDS);
      Object result = following.get(10, TimeUnit.SECONDS);
      if (operation.equals("rename"))
        assertThat(result).isEqualTo(CurriculumErrorCode.CONCEPT_ARCHIVED);
    }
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

  @Test
  void lockingQueriesHideConceptsAndLessonsFromOtherWorkspaces() {
    TenantContext other = newTeacherWorkspace();
    transactions.executeWithoutResult(
        status -> {
          assertThat(concepts.findForUpdate(other, firstId)).isEmpty();
          assertThat(concepts.findByLessonForUpdate(other, lesson.id())).isEmpty();
        });
  }

  private Object write(String operation) {
    return switch (operation) {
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
    throw new AssertionError("Writer did not wait for the concept row lock");
  }
}
