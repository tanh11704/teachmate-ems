package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.application.port.in.ClassroomAccess;
import com.ems.teachmate.classroom.application.port.in.ClassroomCollaboratorUseCase;
import com.ems.teachmate.classroom.application.port.out.ClassroomCollaboratorStore;
import com.ems.teachmate.classroom.application.port.out.ClassroomStore;
import com.ems.teachmate.classroom.application.port.out.EnrollmentLifecycleStore;
import com.ems.teachmate.classroom.application.query.ClassroomCollaboratorList;
import com.ems.teachmate.classroom.application.query.ClassroomCollaboratorView;
import com.ems.teachmate.classroom.application.query.CollaborationInvitation;
import com.ems.teachmate.classroom.application.query.CollaborationInvitationEntry;
import com.ems.teachmate.classroom.application.query.CollaborationInvitationPage;
import com.ems.teachmate.classroom.domain.exception.ArchivedClassroomModificationException;
import com.ems.teachmate.classroom.domain.exception.ClassroomCollaboratorNotFoundException;
import com.ems.teachmate.classroom.domain.exception.ClassroomCollaboratorRejectedException;
import com.ems.teachmate.classroom.domain.exception.ClassroomNotFoundException;
import com.ems.teachmate.classroom.domain.exception.TeacherWorkspaceAccessDeniedException;
import com.ems.teachmate.classroom.domain.model.Classroom;
import com.ems.teachmate.classroom.domain.model.ClassroomCollaborator;
import com.ems.teachmate.classroom.domain.model.ClassroomStatus;
import com.ems.teachmate.classroom.domain.model.CollaboratorRole;
import com.ems.teachmate.classroom.domain.model.CollaboratorStatus;
import com.ems.teachmate.classroom.domain.model.JoinTarget;
import com.ems.teachmate.identity.application.port.in.AccountDirectoryUseCase;
import com.ems.teachmate.identity.application.port.in.AccountDirectoryUseCase.StaffCandidate;
import com.ems.teachmate.identity.application.port.in.AccountDirectoryUseCase.StaffIdentity;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ClassroomCollaboratorService implements ClassroomCollaboratorUseCase {
  private final ClassroomCollaboratorStore collaborators;
  private final ClassroomAccess access;
  private final ClassroomStore classrooms;
  private final EnrollmentLifecycleStore lifecycle;
  private final AccountDirectoryUseCase directory;
  private final Clock clock;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public int revokeAllForMember(UUID workspaceId, UUID accountId, UUID actorId, Instant now) {
    return collaborators.revokeLiveForAccount(
        workspaceId, accountId, actorId, now.truncatedTo(ChronoUnit.MICROS));
  }

  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MICROS);
  }

  private Classroom find(TenantContext t, UUID id) {
    return classrooms.findById(t, id).orElseThrow(ClassroomNotFoundException::new);
  }

  private ClassroomCollaboratorView view(TenantContext t, ClassroomCollaborator row) {
    return ClassroomCollaboratorView.from(
        row, directory.staffByIds(t, List.of(row.accountId())).get(row.accountId()));
  }

  @Transactional(readOnly = true)
  public ClassroomCollaboratorList list(TenantContext t, UUID cls) {
    access.requireReadable(t, cls);
    Classroom classroom = find(t, cls);
    List<ClassroomCollaborator> rows = collaborators.listForClass(t.tenantId(), cls, now());
    Set<UUID> ids = new HashSet<>();
    ids.add(classroom.createdBy());
    rows.forEach(r -> ids.add(r.accountId()));
    Map<UUID, StaffIdentity> identities = directory.staffByIds(t, ids);
    return new ClassroomCollaboratorList(
        identities.getOrDefault(classroom.createdBy(), new StaffIdentity(null, null)),
        rows.stream()
            .map(r -> ClassroomCollaboratorView.from(r, identities.get(r.accountId())))
            .toList());
  }

  @Transactional(timeout = 5)
  public ClassroomCollaboratorView invite(
      TenantContext t, UUID cls, String email, CollaboratorRole role) {
    access.requireAdministrable(t, cls);
    if (lifecycle.lockClass(t, cls).status() == ClassroomStatus.ARCHIVED)
      throw new ArchivedClassroomModificationException();
    // Membership changes hold the same workspace lock and never acquire the class lock.
    // Keep eligibility checks and grant creation atomic with TEACHER role termination.
    directory.lockClassroomMemberships(t);
    access.requireAdministrable(t, cls);
    StaffCandidate candidate =
        directory
            .teacherByEmail(t, email.trim().toLowerCase(Locale.ROOT))
            .orElseThrow(
                () ->
                    rejected(
                        "CLASSROOM_COLLABORATOR_NOT_ELIGIBLE",
                        "Không thể mời tài khoản này cộng tác trong workspace."));
    if (candidate.accountId().equals(t.accountId())
        || candidate.accountId().equals(find(t, cls).createdBy()))
      throw rejected(
          "CLASSROOM_COLLABORATOR_INVALID_TARGET",
          "Không thể mời tài khoản này làm cộng tác viên.");
    if (!candidate.eligible() || candidate.workspaceAdmin())
      throw rejected(
          "CLASSROOM_COLLABORATOR_NOT_ELIGIBLE",
          "Không thể mời tài khoản này cộng tác trong workspace.");
    Instant now = now();
    collaborators.expireStale(t.tenantId(), cls, candidate.accountId(), now);
    if (collaborators.findLive(t.tenantId(), cls, candidate.accountId()).isPresent())
      throw rejected(
          "CLASSROOM_COLLABORATOR_EXISTS", "Tài khoản đã có quyền hoặc lời mời cộng tác đang chờ.");
    return view(
        t,
        collaborators.create(
            ClassroomCollaborator.invite(
                t.tenantId(), cls, candidate.accountId(), role, t.accountId(), now)));
  }

  @Transactional(timeout = 5)
  public ClassroomCollaboratorView revoke(TenantContext t, UUID cls, UUID id) {
    access.requireAdministrable(t, cls);
    lifecycle.lockClass(t, cls);
    directory.lockClassroomMemberships(t);
    access.requireAdministrable(t, cls);
    ClassroomCollaborator row =
        collaborators
            .findInClass(t.tenantId(), cls, id)
            .orElseThrow(ClassroomCollaboratorNotFoundException::new);
    return view(t, collaborators.save(row.revoke(t.accountId(), now())));
  }

  @Transactional(readOnly = true)
  public CollaborationInvitationPage inbox(TenantContext t, int page, int size) {
    if (!directory.canReadClassrooms(t)) throw new TeacherWorkspaceAccessDeniedException();
    if (page < 0)
      throw new ClassroomCollaboratorRejectedException(
          "VALIDATION_ERROR", "/page", "Số trang không được âm.");
    if (size < 1 || size > 100)
      throw new ClassroomCollaboratorRejectedException(
          "VALIDATION_ERROR", "/size", "Kích thước trang phải từ 1 đến 100.");
    Instant now = now();
    ClassroomCollaboratorStore.InboxPage result =
        collaborators.inbox(t.tenantId(), t.accountId(), now, page, size);
    Map<UUID, StaffIdentity> identities =
        directory.staffByIds(
            t,
            result.items().stream()
                .map(CollaborationInvitationEntry::invitedBy)
                .distinct()
                .toList());
    List<CollaborationInvitation> items =
        result.items().stream()
            .map(
                row -> {
                  StaffIdentity actor = identities.get(row.invitedBy());
                  return new CollaborationInvitation(
                      row.id(),
                      row.classroomId(),
                      row.classroomName(),
                      row.subject(),
                      row.role(),
                      actor == null ? null : actor.displayName(),
                      row.invitedAt(),
                      row.expiresAt());
                })
            .toList();
    return new CollaborationInvitationPage(
        items, page, size, result.totalItems(), result.totalPages(), result.hasNext());
  }

  @Transactional(timeout = 5)
  public ClassroomCollaboratorView accept(TenantContext t, UUID id) {
    return respond(t, id, true);
  }

  @Transactional(timeout = 5)
  public ClassroomCollaboratorView decline(TenantContext t, UUID id) {
    return respond(t, id, false);
  }

  private ClassroomCollaboratorView respond(TenantContext t, UUID id, boolean accept) {
    if (!directory.canCollaborate(t)) throw new TeacherWorkspaceAccessDeniedException();
    ClassroomCollaborator row =
        collaborators
            .findForAccount(t.tenantId(), id, t.accountId())
            .orElseThrow(ClassroomCollaboratorNotFoundException::new);
    JoinTarget cls = lifecycle.lockClass(t, row.classroomId());
    directory.lockClassroomMemberships(t);
    // Re-read after the shared class lock; the first lookup may precede a revoke.
    row =
        collaborators
            .findForAccount(t.tenantId(), id, t.accountId())
            .orElseThrow(ClassroomCollaboratorNotFoundException::new);
    if (!directory.canCollaborate(t)) throw new TeacherWorkspaceAccessDeniedException();
    if (accept && row.status() == CollaboratorStatus.ACTIVE) return view(t, row);
    ClassroomCollaborator changed = accept ? row.accept(now()) : row.decline(now());
    if (cls.status() == ClassroomStatus.ARCHIVED)
      throw new ArchivedClassroomModificationException();
    return view(t, collaborators.save(changed));
  }

  private static ClassroomCollaboratorRejectedException rejected(String code, String message) {
    return new ClassroomCollaboratorRejectedException(code, message);
  }
}
