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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

class ConceptPrerequisiteConcurrencyTests extends CurriculumPersistenceTestSupport {
  @Autowired ConceptPrerequisiteUseCase service;
  @Autowired SubjectStore subjects;
  @Autowired TopicStore topics;
  @Autowired ConceptStore concepts;
  @Autowired ConceptPrerequisiteStore edges;
  @MockitoBean RbacStore rbac;

  @Test
  void oppositeEdgesCannotBothCommit() throws Exception {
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
    Concept b =
        concepts.create(tenant, Concept.create(lesson, "B", null, 1, tenant.accountId(), NOW));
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
              edges.countPrerequisites(tenant, subject.id(), a.id())
                  + edges.countPrerequisites(tenant, subject.id(), b.id()))
          .isEqualTo(1);
    } finally {
      start.countDown();
      executor.shutdownNow();
    }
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
      service.add(tenant, concept, prerequisite);
      return "OK";
    } catch (CurriculumConflictException exception) {
      return exception.errorCode().name();
    }
  }
}
