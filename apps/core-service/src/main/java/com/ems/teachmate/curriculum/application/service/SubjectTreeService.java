package com.ems.teachmate.curriculum.application.service;

import com.ems.teachmate.curriculum.application.port.in.SubjectTreeUseCase;
import com.ems.teachmate.curriculum.application.port.out.ConceptStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.port.out.TopicStore;
import com.ems.teachmate.curriculum.application.query.SubjectTreeView;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads a whole subject hierarchy with two flat queries instead of one query per level. */
@Service
public class SubjectTreeService implements SubjectTreeUseCase {
  private final SubjectStore subjects;
  private final TopicStore topics;
  private final ConceptStore concepts;
  private final RbacStore rbac;

  public SubjectTreeService(
      SubjectStore subjects, TopicStore topics, ConceptStore concepts, RbacStore rbac) {
    this.subjects = subjects;
    this.topics = topics;
    this.concepts = concepts;
    this.rbac = rbac;
  }

  @Override
  @Transactional(readOnly = true)
  public SubjectTreeView tree(TenantContext tenant, UUID subjectId) {
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_READ"))
      throw new CurriculumAccessDeniedException();
    Subject subject =
        subjects.findById(tenant, subjectId).orElseThrow(CurriculumNotFoundException::new);
    return SubjectTreeView.of(
        subject,
        topics.findBySubject(tenant, subject.id()),
        concepts.findBySubject(tenant, subject.id()));
  }
}
