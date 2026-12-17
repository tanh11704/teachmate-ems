package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.ems.teachmate.curriculum.application.port.in.ConceptPrerequisiteUseCase;
import com.ems.teachmate.curriculum.application.port.out.*;
import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.model.*;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class ConceptPrerequisiteConcurrencyTests extends CurriculumPersistenceTestSupport {
  @Autowired ConceptPrerequisiteUseCase service;
  @Autowired SubjectStore subjects;
  @Autowired TopicStore topics;
  @Autowired ConceptStore concepts;
  @Autowired ConceptPrerequisiteStore edges;
  @MockitoBean RbacStore rbac;
  @Autowired PlatformTransactionManager transactionManager;

  @Test
  void oppositeEdgesCannotBothCommit() throws Exception {
    oppositeEdges(false);
  }

  @Test
  void oppositeCrossSubjectEdgesCannotBothCommit() throws Exception {
    oppositeEdges(true);
  }

  private void oppositeEdges(boolean crossSubject) throws Exception {
    TenantContext tenant = newTeacherWorkspace();
    when(rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_AUTHOR"))
        .thenReturn(true);
    Subject subject =
        subjects.create(
            tenant, Subject.create(tenant.tenantId(), "Toán", "11", null, tenant.accountId(), NOW));
    Topic chapter =
        topics.create(tenant, Topic.createChapter(subject, "Chương", 0, tenant.accountId(), NOW));
    Topic lesson =
        topics.create(tenant, Topic.createLesson(chapter, "Bài", 0, tenant.accountId(), NOW));
    Concept a =
        concepts.create(tenant, Concept.create(lesson, "A", null, 0, tenant.accountId(), NOW));
    Topic secondLesson = lesson;
    if (crossSubject) {
      Subject other =
          subjects.create(
              tenant, Subject.create(tenant.tenantId(), "Lý", "11", null, tenant.accountId(), NOW));
      Topic otherChapter =
          topics.create(tenant, Topic.createChapter(other, "Chương", 0, tenant.accountId(), NOW));
      secondLesson =
          topics.create(
              tenant, Topic.createLesson(otherChapter, "Bài", 0, tenant.accountId(), NOW));
    }
    Concept b =
        concepts.create(
            tenant, Concept.create(secondLesson, "B", null, 1, tenant.accountId(), NOW));
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService executor = Executors.newFixedThreadPool(2);
    try {
      Future<String> first = executor.submit(() -> add(tenant, a.id(), b.id(), ready, start));
      Future<String> second = executor.submit(() -> add(tenant, b.id(), a.id(), ready, start));
      assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
      start.countDown();
      assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
          .containsExactlyInAnyOrder("OK", CurriculumErrorCode.PREREQUISITE_CYCLE.name());
      assertThat(
              edges.countPrerequisites(tenant, a.id()) + edges.countPrerequisites(tenant, b.id()))
          .isEqualTo(1);
    } finally {
      start.countDown();
      executor.shutdownNow();
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void prerequisiteArchiveFinishingWhileAddWaitsIsObserved(boolean archiveSubject)
      throws Exception {
    TenantContext tenant = newTeacherWorkspace();
    when(rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_AUTHOR"))
        .thenReturn(true);
    Concept a = createConcept(tenant, "Toán");
    Concept b = createConcept(tenant, "Lý");
    TransactionTemplate transactions = new TransactionTemplate(transactionManager);
    CompletableFuture<Void> locked = new CompletableFuture<>();
    CompletableFuture<Void> release = new CompletableFuture<>();
    CompletableFuture<Integer> started = new CompletableFuture<>();
    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      Future<?> archive =
          executor.submit(
              () ->
                  transactions.executeWithoutResult(
                      status -> {
                        Subject subject =
                            subjects.findForUpdate(tenant, a.subjectId()).orElseThrow();
                        locked.complete(null);
                        release.join();
                        if (archiveSubject) subjects.save(tenant, subject.archive(NOW));
                        else concepts.save(tenant, a.archive(NOW));
                      }));
      Future<String> writer;
      try {
        locked.get(10, TimeUnit.SECONDS);
        writer =
            executor.submit(
                () -> {
                  try {
                    transactions.executeWithoutResult(
                        status -> {
                          started.complete(
                              jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                          service.add(tenant, b.id(), a.id(), null);
                        });
                    return "OK";
                  } catch (CurriculumConflictException exception) {
                    return exception.errorCode().name();
                  }
                });
        awaitDatabaseLock(started.get(10, TimeUnit.SECONDS));
      } finally {
        release.complete(null);
      }
      archive.get(10, TimeUnit.SECONDS);
      assertThat(writer.get(10, TimeUnit.SECONDS))
          .isEqualTo(
              (archiveSubject
                      ? CurriculumErrorCode.PREREQUISITE_SUBJECT_ARCHIVED
                      : CurriculumErrorCode.PREREQUISITE_CONCEPT_ARCHIVED)
                  .name());
    }
    assertThat(edges.countPrerequisites(tenant, b.id())).isZero();
  }

  private Concept createConcept(TenantContext tenant, String name) {
    Subject subject =
        subjects.create(
            tenant, Subject.create(tenant.tenantId(), name, "11", null, tenant.accountId(), NOW));
    Topic chapter =
        topics.create(tenant, Topic.createChapter(subject, "Chương", 0, tenant.accountId(), NOW));
    Topic lesson =
        topics.create(tenant, Topic.createLesson(chapter, "Bài", 0, tenant.accountId(), NOW));
    return concepts.create(tenant, Concept.create(lesson, name, null, 0, tenant.accountId(), NOW));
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

  private String add(
      TenantContext tenant,
      UUID concept,
      UUID prerequisite,
      CountDownLatch ready,
      CountDownLatch start)
      throws Exception {
    ready.countDown();
    if (!start.await(10, TimeUnit.SECONDS))
      throw new TimeoutException("Concurrent start timed out");
    try {
      service.add(tenant, concept, prerequisite, null);
      return "OK";
    } catch (CurriculumConflictException exception) {
      return exception.errorCode().name();
    }
  }
}
