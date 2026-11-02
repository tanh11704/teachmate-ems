package com.ems.teachmate.curriculum.application.service;

import com.ems.teachmate.curriculum.application.port.in.CurriculumChangeUseCase;
import com.ems.teachmate.curriculum.application.port.out.ConceptStore;
import com.ems.teachmate.curriculum.application.port.out.CurriculumChangeStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.query.CurriculumChangePage;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CurriculumChangeService implements CurriculumChangeUseCase {
  private final CurriculumChangeStore changes;
  private final SubjectStore subjects;
  private final ConceptStore concepts;
  private final RbacStore rbac;

  public CurriculumChangeService(
      CurriculumChangeStore changes, SubjectStore subjects, ConceptStore concepts, RbacStore rbac) {
    this.changes = changes;
    this.subjects = subjects;
    this.concepts = concepts;
    this.rbac = rbac;
  }

  @Override
  @Transactional(readOnly = true)
  public CurriculumChangePage subjectChanges(
      TenantContext tenant, UUID subjectId, int page, int size) {
    requireRead(tenant);
    validatePage(page, size);
    Subject subject =
        subjects.findById(tenant, subjectId).orElseThrow(CurriculumNotFoundException::new);
    return changes.findBySubject(tenant, subject.id(), page, size);
  }

  @Override
  @Transactional(readOnly = true)
  public CurriculumChangePage conceptChanges(
      TenantContext tenant, UUID conceptId, int page, int size) {
    requireRead(tenant);
    validatePage(page, size);
    Concept concept =
        concepts.findById(tenant, conceptId).orElseThrow(CurriculumNotFoundException::new);
    return changes.findByNode(tenant, concept.id(), page, size);
  }

  private void requireRead(TenantContext tenant) {
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_READ"))
      throw new CurriculumAccessDeniedException();
  }

  private void validatePage(int page, int size) {
    if (page < 0)
      throw new InvalidCurriculumDataException(CurriculumErrorCode.PAGE_INVALID, "/page");
    if (size < 1 || size > 100)
      throw new InvalidCurriculumDataException(CurriculumErrorCode.PAGE_INVALID, "/size");
  }
}
