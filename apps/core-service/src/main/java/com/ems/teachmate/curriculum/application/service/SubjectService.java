package com.ems.teachmate.curriculum.application.service;

import com.ems.teachmate.curriculum.application.command.SaveSubjectCommand;
import com.ems.teachmate.curriculum.application.port.in.SubjectUseCase;
import com.ems.teachmate.curriculum.application.port.out.CurriculumChangeStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.query.SubjectView;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.SubjectStatus;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SubjectService implements SubjectUseCase {
  private static final String READ = "CONTENT_READ";
  private static final String AUTHOR = "CONTENT_AUTHOR";
  private final SubjectStore subjects;
  private final CurriculumChangeStore changes;
  private final RbacStore rbac;
  private final Clock clock;

  public SubjectService(
      SubjectStore subjects, CurriculumChangeStore changes, RbacStore rbac, Clock clock) {
    this.subjects = subjects;
    this.changes = changes;
    this.rbac = rbac;
    this.clock = clock;
  }

  @Override
  @Transactional
  public SubjectView create(SaveSubjectCommand command) {
    TenantContext tenant = command.tenant();
    requirePermission(tenant, AUTHOR);
    Instant now = clock.instant();
    Subject subject =
        Subject.create(
            tenant.tenantId(),
            command.name(),
            command.gradeLevel(),
            command.framework(),
            tenant.accountId(),
            now);
    Subject saved = subjects.create(tenant, subject);
    changes.append(tenant, List.of(CurriculumChange.created(saved, tenant.accountId(), now)));
    return SubjectView.from(saved);
  }

  @Override
  @Transactional
  public SubjectView update(SaveSubjectCommand command) {
    TenantContext tenant = command.tenant();
    requirePermission(tenant, AUTHOR);
    Subject before = findForUpdate(tenant, command.subjectId());
    Instant now = clock.instant();
    Subject updated = before.update(command.name(), command.gradeLevel(), command.framework(), now);
    Subject saved = subjects.save(tenant, updated);
    if (!before.name().equals(saved.name())
        || !before.gradeLevel().equals(saved.gradeLevel())
        || !Objects.equals(before.framework(), saved.framework()))
      changes.append(
          tenant, List.of(CurriculumChange.subjectUpdated(before, saved, tenant.accountId(), now)));
    return SubjectView.from(saved);
  }

  @Override
  @Transactional
  public SubjectView archive(TenantContext tenant, UUID subjectId) {
    requirePermission(tenant, AUTHOR);
    Subject before = findForUpdate(tenant, subjectId);
    Instant now = clock.instant();
    Subject saved = subjects.save(tenant, before.archive(now));
    if (before.status() != saved.status())
      changes.append(tenant, List.of(CurriculumChange.archived(saved, tenant.accountId(), now)));
    return SubjectView.from(saved);
  }

  @Override
  @Transactional
  public SubjectView restore(TenantContext tenant, UUID subjectId) {
    requirePermission(tenant, AUTHOR);
    Subject before = findForUpdate(tenant, subjectId);
    Instant now = clock.instant();
    Subject saved = subjects.save(tenant, before.restore(now));
    changes.append(tenant, List.of(CurriculumChange.restored(saved, tenant.accountId(), now)));
    return SubjectView.from(saved);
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

  private Subject findForUpdate(TenantContext tenant, UUID subjectId) {
    return subjects.findForUpdate(tenant, subjectId).orElseThrow(CurriculumNotFoundException::new);
  }

  private void requirePermission(TenantContext tenant, String permission) {
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), permission))
      throw new CurriculumAccessDeniedException();
  }
}
