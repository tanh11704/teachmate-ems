package com.ems.teachmate.identity.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.domain.exception.MembershipRoleConflictException;
import com.ems.teachmate.identity.domain.model.Membership;
import com.ems.teachmate.identity.domain.model.MembershipStatus;
import com.ems.teachmate.identity.domain.model.StaffSeatRoles;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.MembershipEntity;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.mapper.MembershipMapper;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.repository.JpaMembershipRepository;
import jakarta.persistence.Query;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaMembershipStore implements MembershipStore {
  private final JpaMembershipRepository repository;
  private final MembershipMapper mapper;
  private final jakarta.persistence.EntityManager entityManager;

  public long countActiveStaff(UUID workspaceId) {
    return entityManager
        .createQuery(
            "select count(distinct m.accountId) from MembershipEntity m where m.workspaceId=:workspace and m.status=:status and m.role in :roles",
            Long.class)
        .setParameter("workspace", workspaceId)
        .setParameter("status", MembershipStatus.ACTIVE)
        .setParameter("roles", StaffSeatRoles.ALL)
        .getSingleResult();
  }

  public void lockSeats(UUID workspaceId) {
    lockSeats(workspaceId, 0);
  }

  public void lockSeats(UUID workspaceId, int timeoutMillis) {
    Query query =
        entityManager
            .createNativeQuery(
                "SELECT pg_advisory_xact_lock(hashtextextended(cast(:workspace as text),107))")
            .setParameter("workspace", workspaceId.toString());
    if (timeoutMillis > 0) query.setHint("jakarta.persistence.query.timeout", timeoutMillis);
    query.getSingleResult();
  }

  @Override
  public List<Membership> findAllByWorkspaceId(UUID workspaceId) {
    return repository.findByWorkspaceIdOrderByCreatedAt(workspaceId).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public Optional<Membership> findByIdAndWorkspaceIdForUpdate(UUID id, UUID workspaceId) {
    return repository.findWithLockByIdAndWorkspaceId(id, workspaceId).map(mapper::toDomain);
  }

  @Override
  public List<Membership> lockActiveByWorkspaceIdAndRole(UUID workspaceId, String role) {
    return repository
        .findWithLockByWorkspaceIdAndRoleAndStatusOrderById(
            workspaceId, role, MembershipStatus.ACTIVE)
        .stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public boolean existsByAccountIdAndWorkspaceIdAndRole(
      UUID accountId, UUID workspaceId, String role) {
    return repository.existsByAccountIdAndWorkspaceIdAndRole(accountId, workspaceId, role);
  }

  @Override
  public Membership save(Membership membership) {
    try {
      return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(membership)));
    } catch (DataIntegrityViolationException exception) {
      Throwable cause = exception.getCause();
      if (cause instanceof ConstraintViolationException violation
          && "uk_membership_account_workspace_role".equals(violation.getConstraintName())) {
        throw new MembershipRoleConflictException();
      }
      throw exception;
    }
  }

  @Override
  public Membership create(Membership membership) {
    return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(membership)));
  }

  @Override
  public List<Membership> findActiveByAccountId(UUID accountId) {
    return repository.findByAccountIdAndStatus(accountId, MembershipStatus.ACTIVE).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public boolean hasActiveRole(UUID accountId, UUID workspaceId, String role) {
    return repository.existsByAccountIdAndWorkspaceIdAndRoleAndStatus(
        accountId, workspaceId, role, MembershipStatus.ACTIVE);
  }

  @Override
  public boolean hasActiveMembershipRow(UUID accountId, UUID workspaceId) {
    return repository.existsByAccountIdAndWorkspaceIdAndStatus(
        accountId, workspaceId, MembershipStatus.ACTIVE);
  }

  @Override
  public java.util.Set<UUID> activeMembershipAccountIds(UUID workspaceId) {
    return repository.findAccountIdsByWorkspaceAndStatus(workspaceId, MembershipStatus.ACTIVE);
  }

  @Override
  public java.util.Set<UUID> eligibleClassroomStudents(java.util.Collection<UUID> accountIds) {
    return accountIds.isEmpty()
        ? java.util.Set.of()
        : repository.eligibleClassroomStudents(accountIds);
  }

  @Override
  public java.util.Set<UUID> suspendedAccounts(
      UUID workspaceId, java.util.Collection<UUID> accountIds) {
    return accountIds.isEmpty()
        ? java.util.Set.of()
        : repository.suspendedAccounts(workspaceId, accountIds);
  }

  @Override
  public boolean hasSuspendedMembership(UUID accountId, UUID workspaceId) {
    return repository.existsByAccountIdAndWorkspaceIdAndStatus(
        accountId, workspaceId, MembershipStatus.SUSPENDED);
  }

  @Override
  public Membership activate(UUID accountId, UUID workspaceId, String role, java.time.Instant now) {
    Optional<MembershipEntity> existing =
        repository.findByAccountIdAndWorkspaceIdAndRole(accountId, workspaceId, role);
    if (existing.isPresent()) {
      MembershipEntity entity = existing.orElseThrow();
      entity.setStatus(MembershipStatus.ACTIVE);
      return mapper.toDomain(repository.saveAndFlush(entity));
    }
    return create(
        new Membership(
            UUID.randomUUID(), accountId, workspaceId, role, MembershipStatus.ACTIVE, now));
  }
}
