package com.ems.teachmate.guardian.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.guardian.application.port.out.GuardianInvitationStore;
import com.ems.teachmate.guardian.domain.model.GuardianInvitation;
import com.ems.teachmate.guardian.infrastructure.persistence.jpa.mapper.GuardianInvitationMapper;
import com.ems.teachmate.guardian.infrastructure.persistence.jpa.repository.JpaGuardianInvitationRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaGuardianInvitationStore implements GuardianInvitationStore {
  private final JpaGuardianInvitationRepository repository;
  private final GuardianInvitationMapper mapper;
  private final EntityManager entityManager;

  public void lockStudent(UUID id) {
    // Transaction-scoped, guardian-owned serialization. No identity table access.
    entityManager
        .createNativeQuery(
            "select pg_advisory_xact_lock(hashtextextended(cast(:studentId as text), 35))")
        .setParameter("studentId", id.toString())
        .getSingleResult();
    // Discard pre-lock snapshots before re-reading invitation/link state.
    entityManager.clear();
  }

  public GuardianInvitation save(GuardianInvitation i) {
    return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(i)));
  }

  public Optional<GuardianInvitation> findBySecretHashes(String t, String c) {
    return repository.findByTokenHashOrCodeHash(t, c).map(mapper::toDomain);
  }

  public Optional<GuardianInvitation> findBySecretHashesForUpdate(String t, String c) {
    return repository.lockByHashes(t, c).map(mapper::toDomain);
  }

  public Optional<GuardianInvitation> findByIdAndStudent(UUID id, UUID student) {
    return repository.findByIdAndStudentAccountId(id, student).map(mapper::toDomain);
  }

  public Optional<GuardianInvitation> findByIdAndSourceWorkspace(UUID id, UUID workspace) {
    return repository.findByIdAndSourceWorkspaceId(id, workspace).map(mapper::toDomain);
  }

  public List<GuardianInvitation> findAllByStudent(UUID student) {
    return repository.findByStudentAccountIdOrderByCreatedAtDescIdDesc(student).stream()
        .map(mapper::toDomain)
        .toList();
  }

  public List<GuardianInvitation> findAllBySourceWorkspace(UUID workspace) {
    return repository.findBySourceWorkspaceIdOrderByCreatedAtDescIdDesc(workspace).stream()
        .map(mapper::toDomain)
        .toList();
  }

  public void revokePending(UUID student, String email, Instant now) {
    repository.revokePending(student, email, now);
  }
}
