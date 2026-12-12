package com.ems.teachmate.curriculum.application.service;

import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Guards shared by use cases that change chapters, lessons and concepts of a subject. */
@Component
public class CurriculumAccess {
  private static final String AUTHOR = "CONTENT_AUTHOR";
  private final RbacStore rbac;
  private final SubjectStore subjects;

  public CurriculumAccess(RbacStore rbac, SubjectStore subjects) {
    this.rbac = rbac;
    this.subjects = subjects;
  }

  /** Checked before any lookup so callers without permission cannot probe which ids exist. */
  public void requireAuthor(TenantContext tenant) {
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), AUTHOR))
      throw new CurriculumAccessDeniedException();
  }

  /**
   * Only an active subject of the current workspace can have its hierarchy changed.
   *
   * <p>The subject row lock serializes writes to one tree. Callers take it before reading or
   * locking any node, so writers cannot deadlock or act on a node read before they waited.
   * Prerequisite writers must acquire the workspace advisory graph lock BEFORE any subject row
   * lock. They are serialized; other tree writers hold one subject lock and never wait on the graph
   * lock, so taking both subjects for a cross-subject edge cannot form a deadlock.
   */
  public Subject activeSubject(TenantContext tenant, UUID subjectId) {
    return requireActive(subjects.findForUpdate(tenant, subjectId));
  }

  /** Same guard as {@link #activeSubject}, for writes addressed by a chapter or lesson id. */
  public Subject activeSubjectOfTopic(TenantContext tenant, UUID topicId) {
    return requireActive(subjects.findForUpdateByTopic(tenant, topicId));
  }

  /** Same guard as {@link #activeSubject}, for writes addressed by a concept id. */
  public Subject activeSubjectOfConcept(TenantContext tenant, UUID conceptId) {
    return requireActive(subjects.findForUpdateByConcept(tenant, conceptId));
  }

  /**
   * Locks the concept's subject without requiring it to be active. Graph lock must be held first.
   */
  public Subject subjectOfConceptForUpdate(TenantContext tenant, UUID conceptId) {
    return subjects
        .findForUpdateByConcept(tenant, conceptId)
        .orElseThrow(CurriculumNotFoundException::new);
  }

  private static Subject requireActive(Optional<Subject> found) {
    Subject subject = found.orElseThrow(CurriculumNotFoundException::new);
    subject.requireActive();
    return subject;
  }
}
