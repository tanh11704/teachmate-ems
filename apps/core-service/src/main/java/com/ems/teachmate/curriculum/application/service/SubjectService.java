package com.ems.teachmate.curriculum.application.service;

import com.ems.teachmate.curriculum.application.command.SaveSubjectCommand;
import com.ems.teachmate.curriculum.application.port.in.SubjectUseCase;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.query.SubjectView;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.SubjectStatus;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SubjectService implements SubjectUseCase {
  private static final String READ = "CONTENT_READ";
  private static final String AUTHOR = "CONTENT_AUTHOR";
  private final SubjectStore subjects;
  private final RbacStore rbac;
  private final Clock clock;

  public SubjectService(SubjectStore subjects, RbacStore rbac, Clock clock) {
    this.subjects = subjects;
    this.rbac = rbac;
    this.clock = clock;
  }

  @Override
  @Transactional
  public SubjectView create(SaveSubjectCommand command) {
    TenantContext tenant = command.tenant();
    requirePermission(tenant, AUTHOR);
    Subject subject =
        Subject.create(
            tenant.tenantId(),
            command.name(),
            command.gradeLevel(),
            command.framework(),
            tenant.accountId(),
            clock.instant());
    return SubjectView.from(subjects.create(tenant, subject));
  }

  @Override
  @Transactional
  public SubjectView update(SaveSubjectCommand command) {
    TenantContext tenant = command.tenant();
    requirePermission(tenant, AUTHOR);
    Subject updated =
        find(tenant, command.subjectId())
            .update(command.name(), command.gradeLevel(), command.framework(), clock.instant());
    return SubjectView.from(subjects.save(tenant, updated));
  }

  @Override
  @Transactional
  public SubjectView archive(TenantContext tenant, UUID subjectId) {
    requirePermission(tenant, AUTHOR);
    return SubjectView.from(
        subjects.save(tenant, find(tenant, subjectId).archive(clock.instant())));
  }

  @Override
  @Transactional(readOnly = true)
  public SubjectView get(TenantContext tenant, UUID subjectId) {
    requirePermission(tenant, READ);
    return SubjectView.from(find(tenant, subjectId));
  }

  @Override
  @Transactional(readOnly = true)
  public List<SubjectView> list(
      TenantContext tenant, String query, String gradeLevel, SubjectStatus status) {
    requirePermission(tenant, READ);
    return subjects.findAll(tenant, query, gradeLevel, status).stream()
        .map(SubjectView::from)
        .toList();
  }

  private Subject find(TenantContext tenant, UUID subjectId) {
    return subjects.findById(tenant, subjectId).orElseThrow(CurriculumNotFoundException::new);
  }

  private void requirePermission(TenantContext tenant, String permission) {
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), permission))
      throw new CurriculumAccessDeniedException();
  }
}
