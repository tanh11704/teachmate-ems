package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.when;

import com.ems.teachmate.curriculum.application.command.SaveSubjectCommand;
import com.ems.teachmate.curriculum.application.port.in.SubjectUseCase;
import com.ems.teachmate.curriculum.application.port.out.CurriculumChangeStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.SubjectStatus;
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
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

class SubjectConcurrencyTests extends CurriculumPersistenceTestSupport {
  @Autowired SubjectUseCase service;
  @Autowired SubjectStore subjects;
  @Autowired CurriculumChangeStore changes;
  @Autowired PlatformTransactionManager transactionManager;
  @MockitoBean RbacStore rbac;
  private TenantContext teacher;
  private UUID subjectId;
  private TransactionTemplate transactions;

  @BeforeEach
  void createSubject() {
    teacher = newTeacherWorkspace();
    when(rbac.hasEffectivePermission(teacher.accountId(), teacher.tenantId(), "CONTENT_AUTHOR"))
        .thenReturn(true);
    subjectId = service.create(new SaveSubjectCommand(teacher, null, "Toán", "Lớp 10", null)).id();
    transactions = new TransactionTemplate(transactionManager);
  }

  @ParameterizedTest
  @CsvSource({"archive,update", "update,archive", "archive,archive", "restore,restore"})
  void waitingWriterUsesCommittedSubjectState(String firstOperation, String nextOperation)
      throws Exception {
    if (firstOperation.equals("restore")) service.archive(teacher, subjectId);
    CompletableFuture<Void> locked = new CompletableFuture<>();
    CompletableFuture<Void> release = new CompletableFuture<>();
    CompletableFuture<Integer> started = new CompletableFuture<>();
    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      Future<?> first =
          executor.submit(
              () ->
                  transactions.execute(
                      status -> {
                        subjects.findForUpdate(teacher, subjectId).orElseThrow();
                        locked.complete(null);
                        release.orTimeout(15, TimeUnit.SECONDS).join();
                        return write(firstOperation);
                      }));
      Future<Object> next;
      try {
        locked.get(10, TimeUnit.SECONDS);
        next =
            executor.submit(
                () -> {
                  try {
                    return transactions.execute(
                        status -> {
                          started.complete(
                              jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                          return write(nextOperation);
                        });
                  } catch (CurriculumConflictException conflict) {
                    return conflict.errorCode();
                  }
                });
        awaitDatabaseLock(started.get(10, TimeUnit.SECONDS));
      } finally {
        release.complete(null);
      }
      first.get(10, TimeUnit.SECONDS);
      Object result = next.get(10, TimeUnit.SECONDS);
      if (nextOperation.equals("restore"))
        assertThat(result).isEqualTo(CurriculumErrorCode.SUBJECT_ACTIVE);
      if (nextOperation.equals("update"))
        assertThat(result).isEqualTo(CurriculumErrorCode.SUBJECT_ARCHIVED);
    }
    Subject stored = subjects.findById(teacher, subjectId).orElseThrow();
    assertThat(stored.status())
        .isEqualTo(
            firstOperation.equals("restore") ? SubjectStatus.ACTIVE : SubjectStatus.ARCHIVED);
    assertThat(stored.name()).isEqualTo(firstOperation.equals("update") ? "Đại số" : "Toán");
    assertThat(stored.gradeLevel())
        .isEqualTo(firstOperation.equals("update") ? "Lớp 11" : "Lớp 10");
    List<String> expected =
        firstOperation.equals("restore")
            ? List.of("RESTORED", "ARCHIVED", "CREATED")
            : firstOperation.equals("update")
                ? List.of("ARCHIVED", "SUBJECT_UPDATED", "CREATED")
                : List.of("ARCHIVED", "CREATED");
    assertThat(changes.findBySubject(teacher, subjectId, 0, 20).items())
        .extracting(change -> change.action().name())
        .containsExactlyElementsOf(expected);
  }

  @Test
  void updateSeesCommittedArchiveEvenWhenItsTransactionAlreadyReadTheSubject() {
    TransactionTemplate archiveTransaction = new TransactionTemplate(transactionManager);
    archiveTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

    assertThatExceptionOfType(CurriculumConflictException.class)
        .isThrownBy(
            () ->
                transactions.executeWithoutResult(
                    status -> {
                      assertThat(subjects.findById(teacher, subjectId).orElseThrow().status())
                          .isEqualTo(SubjectStatus.ACTIVE);
                      archiveTransaction.executeWithoutResult(
                          ignored -> service.archive(teacher, subjectId));
                      service.update(
                          new SaveSubjectCommand(teacher, subjectId, "Đại số", "Lớp 11", null));
                    }))
        .satisfies(
            error -> assertThat(error.errorCode()).isEqualTo(CurriculumErrorCode.SUBJECT_ARCHIVED));

    Subject stored = subjects.findById(teacher, subjectId).orElseThrow();
    assertThat(stored.status()).isEqualTo(SubjectStatus.ARCHIVED);
    assertThat(stored.name()).isEqualTo("Toán");
    assertThat(changes.findBySubject(teacher, subjectId, 0, 20).items())
        .extracting(change -> change.action().name())
        .containsExactly("ARCHIVED", "CREATED");
  }

  @Test
  void lockingLookupHidesSubjectsFromOtherWorkspaces() {
    TenantContext other = newTeacherWorkspace();
    transactions.executeWithoutResult(
        status -> assertThat(subjects.findForUpdate(other, subjectId)).isEmpty());
  }

  private Object write(String operation) {
    if (operation.equals("restore")) return service.restore(teacher, subjectId);
    return operation.equals("archive")
        ? service.archive(teacher, subjectId)
        : service.update(new SaveSubjectCommand(teacher, subjectId, "Đại số", "Lớp 11", null));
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
