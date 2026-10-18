package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.application.command.CreateClassroomCommand;
import com.ems.teachmate.classroom.application.command.UpdateClassroomCommand;
import com.ems.teachmate.classroom.application.port.in.ClassroomAccess;
import com.ems.teachmate.classroom.application.port.in.ClassroomUseCase;
import com.ems.teachmate.classroom.application.port.out.ClassroomStore;
import com.ems.teachmate.classroom.application.query.ClassroomView;
import com.ems.teachmate.classroom.domain.exception.ArchivedClassroomModificationException;
import com.ems.teachmate.classroom.domain.exception.ClassroomAccessDeniedException;
import com.ems.teachmate.classroom.domain.exception.ClassroomNotFoundException;
import com.ems.teachmate.classroom.domain.exception.JoinCodeGenerationException;
import com.ems.teachmate.classroom.domain.exception.TeacherWorkspaceAccessDeniedException;
import com.ems.teachmate.classroom.domain.model.Classroom;
import com.ems.teachmate.classroom.domain.model.ClassroomStatus;
import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClassroomService implements ClassroomUseCase, ClassroomAccess {
  private static final char[] JOIN_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
  private final ClassroomStore classrooms;
  private final MembershipStore memberships;
  private final RbacStore rbac;
  private final DomainEventPublisher events;
  private final SecureRandom random = new SecureRandom();

  public ClassroomService(
      ClassroomStore classrooms,
      MembershipStore memberships,
      RbacStore rbac,
      DomainEventPublisher events) {
    this.classrooms = classrooms;
    this.memberships = memberships;
    this.rbac = rbac;
    this.events = events;
  }

  @Transactional
  @Override
  public ClassroomView create(CreateClassroomCommand command) {
    TenantContext tenant = command.tenant();
    requirePermission(tenant, "CLASSROOM_MANAGE");
    Instant now = Clock.systemUTC().instant();
    Classroom classroom =
        new Classroom(
            UUID.randomUUID(),
            tenant.tenantId(),
            tenant.accountId(),
            command.name().trim(),
            command.subject().trim(),
            normalizeOptional(command.gradeLevel()),
            uniqueJoinCode(tenant),
            ClassroomStatus.ACTIVE,
            now,
            now);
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
    return ClassroomView.from(created);
  }

  @Transactional(readOnly = true)
  @Override
  public List<ClassroomView> findAll(TenantContext tenant) {
    requirePermission(tenant, "CLASSROOM_READ");
    return classrooms.findAll(tenant).stream().map(ClassroomView::from).toList();
  }

  @Transactional(readOnly = true)
  @Override
  public ClassroomView get(TenantContext tenant, UUID classroomId) {
    requirePermission(tenant, "CLASSROOM_READ");
    return classrooms
        .findById(tenant, classroomId)
        .map(ClassroomView::from)
        .orElseThrow(ClassroomNotFoundException::new);
  }

  @Transactional
  @Override
  public ClassroomView update(UpdateClassroomCommand command) {
    TenantContext tenant = command.tenant();
    requirePermission(tenant, "CLASSROOM_MANAGE");
    Classroom classroom = find(tenant, command.classroomId());
    if (classroom.status() == ClassroomStatus.ARCHIVED)
      throw new ArchivedClassroomModificationException();
    return ClassroomView.from(
        classrooms.save(
            tenant,
            classroom.update(
                command.name().trim(),
                command.subject().trim(),
                normalizeOptional(command.gradeLevel()),
                Clock.systemUTC().instant())));
  }

  @Transactional
  @Override
  public ClassroomView archive(TenantContext tenant, UUID classroomId) {
    requirePermission(tenant, "CLASSROOM_MANAGE");
    return ClassroomView.from(
        classrooms.save(tenant, find(tenant, classroomId).archive(Clock.systemUTC().instant())));
  }

  @Transactional
  @Override
  public ClassroomView clone(TenantContext tenant, UUID classroomId, String name) {
    requirePermission(tenant, "CLASSROOM_MANAGE");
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
            uniqueJoinCode(tenant),
            ClassroomStatus.ACTIVE,
            now,
            now);
    return ClassroomView.from(classrooms.create(tenant, cloned));
  }

  @Override
  @Transactional(readOnly = true)
  public void requireReadable(TenantContext tenant, UUID classroomId) {
    requirePermission(tenant, "CLASSROOM_READ");
    find(tenant, classroomId);
  }

  @Override
  @Transactional(readOnly = true)
  public void requireManageable(TenantContext tenant, UUID classroomId) {
    requirePermission(tenant, "CLASSROOM_MANAGE");
    find(tenant, classroomId);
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

  private String uniqueJoinCode(TenantContext tenant) {
    for (int attempt = 0; attempt < 10; attempt++) {
      StringBuilder code = new StringBuilder(8);
      for (int index = 0; index < 8; index++)
        code.append(JOIN_CODE_ALPHABET[random.nextInt(JOIN_CODE_ALPHABET.length)]);
      String candidate = code.toString().toUpperCase(Locale.ROOT);
      if (!classrooms.joinCodeExists(tenant, candidate)) return candidate;
    }
    throw new JoinCodeGenerationException();
  }

  private static String normalizeOptional(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }
}
