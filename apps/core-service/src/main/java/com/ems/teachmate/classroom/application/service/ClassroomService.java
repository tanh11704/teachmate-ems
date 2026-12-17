package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.application.command.CreateClassroomCommand;
import com.ems.teachmate.classroom.application.command.UpdateClassroomCommand;
import com.ems.teachmate.classroom.application.port.in.ClassroomAccess;
import com.ems.teachmate.classroom.application.port.in.ClassroomUseCase;
import com.ems.teachmate.classroom.application.port.out.ClassroomCollaboratorStore;
import com.ems.teachmate.classroom.application.port.out.ClassroomStore;
import com.ems.teachmate.classroom.application.query.ClassroomJoinSummary;
import com.ems.teachmate.classroom.application.query.ClassroomView;
import com.ems.teachmate.classroom.domain.exception.ArchivedClassroomModificationException;
import com.ems.teachmate.classroom.domain.exception.ClassroomAccessDeniedException;
import com.ems.teachmate.classroom.domain.exception.ClassroomNotFoundException;
import com.ems.teachmate.classroom.domain.exception.TeacherWorkspaceAccessDeniedException;
import com.ems.teachmate.classroom.domain.model.Classroom;
import com.ems.teachmate.classroom.domain.model.ClassroomAccessLevel;
import com.ems.teachmate.classroom.domain.model.ClassroomStatus;
import com.ems.teachmate.classroom.domain.model.CollaboratorRole;
import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.subscription.application.port.in.TenantEntitlementUseCase;
import com.ems.teachmate.subscription.domain.model.QuotaCode;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClassroomService implements ClassroomUseCase, ClassroomAccess {
  private final ClassroomStore classrooms;
  private final ClassroomCollaboratorStore collaborators;
  private final MembershipStore memberships;
  private final RbacStore rbac;
  private final DomainEventPublisher events;
  private final JoinCodeGenerator codes;
  private final TenantEntitlementUseCase entitlements;

  public ClassroomService(
      ClassroomStore classrooms,
      ClassroomCollaboratorStore collaborators,
      MembershipStore memberships,
      RbacStore rbac,
      DomainEventPublisher events,
      JoinCodeGenerator codes,
      TenantEntitlementUseCase entitlements) {
    this.entitlements = entitlements;
    this.collaborators = collaborators;
    this.classrooms = classrooms;
    this.memberships = memberships;
    this.rbac = rbac;
    this.events = events;
    this.codes = codes;
  }

  @Override
  @Transactional(readOnly = true)
  public void requireCreateAccess(TenantContext tenant) {
    requirePermission(tenant, "CLASSROOM_MANAGE");
  }

  @Transactional
  @Override
  public ClassroomView create(CreateClassroomCommand command) {
    TenantContext tenant = command.tenant();
    requirePermission(tenant, "CLASSROOM_MANAGE");
    classrooms.lockQuota(tenant);
    entitlements.requireCapacity(
        tenant.tenantId(), QuotaCode.CLASSROOMS, classrooms.countActive(tenant));
    Instant now = Clock.systemUTC().instant();
    Classroom classroom =
        new Classroom(
            UUID.randomUUID(),
            tenant.tenantId(),
            tenant.accountId(),
            command.name().trim(),
            command.subject().trim(),
            normalizeOptional(command.gradeLevel()),
            Classroom.normalizeAcademicYear(command.academicYear()),
            codes.generate(tenant),
            ClassroomStatus.ACTIVE,
            now,
            now,
            null);
    Classroom created = classrooms.create(tenant, classroom);
    events.publish(
        new DomainEventEnvelope(
            UUID.randomUUID(),
            "classroom.created",
            1,
            tenant.tenantId(),
            created.id(),
            now,
            now,
            tenant.correlationId(),
            null,
            "core-service",
            Map.of(
                "classroomId", created.id().toString(),
                "createdBy", created.createdBy().toString(),
                "name", created.name())));
    return view(tenant, created);
  }

  @Transactional(readOnly = true)
  @Override
  public List<ClassroomView> findAll(TenantContext tenant) {
    requirePermission(tenant, "CLASSROOM_READ");
    boolean admin = isAdmin(tenant);
    List<Classroom> items =
        admin ? classrooms.findAll(tenant) : classrooms.findVisible(tenant, tenant.accountId());
    Map<UUID, CollaboratorRole> roles =
        collaborators.activeRoles(
            tenant.tenantId(), tenant.accountId(), items.stream().map(Classroom::id).toList());
    boolean manage =
        rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CLASSROOM_MANAGE");
    Map<UUID, ClassroomJoinSummary> summaries =
        classrooms.joinSummaries(tenant, items.stream().map(Classroom::id).toList());
    return items.stream()
        .filter(
            item ->
                admin
                    || item.createdBy().equals(tenant.accountId())
                    || roles.containsKey(item.id()))
        .map(
            item ->
                ClassroomView.from(
                    item,
                    summaries.get(item.id()),
                    admin
                        ? ClassroomAccessLevel.WORKSPACE_ADMIN
                        : item.createdBy().equals(tenant.accountId())
                            ? ClassroomAccessLevel.OWNER
                            : ClassroomAccessLevel.valueOf(roles.get(item.id()).name()),
                    manage))
        .toList();
  }

  @Transactional(readOnly = true)
  @Override
  public ClassroomView get(TenantContext tenant, UUID classroomId) {
    requirePermission(tenant, "CLASSROOM_READ");
    return classrooms
        .findById(tenant, classroomId)
        .map(item -> view(tenant, item))
        .orElseThrow(ClassroomNotFoundException::new);
  }

  @Transactional
  @Override
  public ClassroomView update(UpdateClassroomCommand command) {
    TenantContext tenant = command.tenant();
    requireManageable(tenant, command.classroomId());
    Classroom classroom = find(tenant, command.classroomId());
    if (classroom.status() == ClassroomStatus.ARCHIVED)
      throw new ArchivedClassroomModificationException();
    return view(
        tenant,
        classrooms.save(
            tenant,
            classroom.update(
                command.name().trim(),
                command.subject().trim(),
                normalizeOptional(command.gradeLevel()),
                Classroom.normalizeAcademicYear(command.academicYear()),
                Clock.systemUTC().instant())));
  }

  @Transactional
  @Override
  public ClassroomView archive(TenantContext tenant, UUID classroomId) {
    requireAdministrable(tenant, classroomId);
    return view(
        tenant,
        classrooms.save(tenant, find(tenant, classroomId).archive(Clock.systemUTC().instant())));
  }

  @Transactional
  @Override
  public ClassroomView clone(TenantContext tenant, UUID classroomId, String name) {
    requireAdministrable(tenant, classroomId);
    classrooms.lockQuota(tenant);
    entitlements.requireCapacity(
        tenant.tenantId(), QuotaCode.CLASSROOMS, classrooms.countActive(tenant));
    Classroom source = find(tenant, classroomId);
    Instant now = Clock.systemUTC().instant();
    Classroom cloned =
        new Classroom(
            UUID.randomUUID(),
            tenant.tenantId(),
            tenant.accountId(),
            name == null || name.isBlank() ? "Bản sao - " + source.name() : name.trim(),
            source.subject(),
            source.gradeLevel(),
            source.academicYear(),
            codes.generate(tenant),
            ClassroomStatus.ACTIVE,
            now,
            now,
            null);
    return view(tenant, classrooms.create(tenant, cloned));
  }

  @Override
  @Transactional(readOnly = true)
  public void requireWorkspaceReadable(TenantContext tenant, UUID classroomId) {
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CLASSROOM_READ"))
      throw new ClassroomAccessDeniedException();
    find(tenant, classroomId);
  }

  @Override
  @Transactional(readOnly = true)
  public String classroomStatus(TenantContext tenant, UUID classroomId) {
    return find(tenant, classroomId).status().name();
  }

  @Override
  @Transactional(readOnly = true)
  public ClassroomAccessLevel requireReadable(TenantContext tenant, UUID classroomId) {
    requirePermission(tenant, "CLASSROOM_READ");
    return accessLevel(tenant, find(tenant, classroomId));
  }

  @Override
  @Transactional(readOnly = true)
  public void requireAnalyticsReadable(TenantContext tenant, UUID classroomId) {
    if (memberships.hasActiveRole(tenant.accountId(), tenant.tenantId(), "REVIEWER")
        && !hasClassroomRole(tenant)) {
      requireWorkspaceReadable(tenant, classroomId);
      collaborators
          .activeRole(tenant.tenantId(), classroomId, tenant.accountId())
          .orElseThrow(ClassroomNotFoundException::new);
      return;
    }
    requireReadable(tenant, classroomId);
  }

  @Override
  @Transactional(readOnly = true)
  public void requireManageable(TenantContext tenant, UUID classroomId) {
    requirePermission(tenant, "CLASSROOM_MANAGE");
    if (!accessLevel(tenant, find(tenant, classroomId)).canManageStudents())
      throw new ClassroomAccessDeniedException();
  }

  @Override
  @Transactional(readOnly = true)
  public void requireAdministrable(TenantContext tenant, UUID classroomId) {
    requirePermission(tenant, "CLASSROOM_MANAGE");
    if (!accessLevel(tenant, find(tenant, classroomId)).canAdminister())
      throw new ClassroomAccessDeniedException();
  }

  private boolean isAdmin(TenantContext t) {
    return memberships.hasActiveRole(t.accountId(), t.tenantId(), "ORG_OWNER")
        || memberships.hasActiveRole(t.accountId(), t.tenantId(), "ORG_MANAGER");
  }

  private ClassroomAccessLevel accessLevel(TenantContext t, Classroom item) {
    if (isAdmin(t)) return ClassroomAccessLevel.WORKSPACE_ADMIN;
    if (item.createdBy().equals(t.accountId())) return ClassroomAccessLevel.OWNER;
    return collaborators
        .activeRole(t.tenantId(), item.id(), t.accountId())
        .map(r -> ClassroomAccessLevel.valueOf(r.name()))
        .orElseThrow(ClassroomNotFoundException::new);
  }

  private ClassroomView view(TenantContext tenant, Classroom item) {
    return ClassroomView.from(
        item,
        classrooms.joinSummaries(tenant, List.of(item.id())).get(item.id()),
        accessLevel(tenant, item),
        rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CLASSROOM_MANAGE"));
  }

  private Classroom find(TenantContext tenant, UUID classroomId) {
    return classrooms.findById(tenant, classroomId).orElseThrow(ClassroomNotFoundException::new);
  }

  private void requirePermission(TenantContext tenant, String permission) {
    if (!hasClassroomRole(tenant)) throw new TeacherWorkspaceAccessDeniedException();
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), permission))
      throw new ClassroomAccessDeniedException();
  }

  private boolean hasClassroomRole(TenantContext tenant) {
    return memberships.hasActiveRole(tenant.accountId(), tenant.tenantId(), "TEACHER")
        || memberships.hasActiveRole(tenant.accountId(), tenant.tenantId(), "ORG_OWNER")
        || memberships.hasActiveRole(tenant.accountId(), tenant.tenantId(), "ORG_MANAGER");
  }

  private static String normalizeOptional(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }
}
