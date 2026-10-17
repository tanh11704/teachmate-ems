package com.ems.teachmate.curriculum.application.service;

import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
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

  /** Only an active subject of the current workspace can have its hierarchy changed. */
  public Subject activeSubject(TenantContext tenant, UUID subjectId) {
    Subject subject =
        subjects.findById(tenant, subjectId).orElseThrow(CurriculumNotFoundException::new);
    subject.requireActive();
    return subject;
  }
}
