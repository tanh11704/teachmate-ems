package com.ems.teachmate.guardian.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.guardian.application.port.out.GuardianLinkStore;
import com.ems.teachmate.guardian.domain.model.*;
import com.ems.teachmate.guardian.infrastructure.persistence.jpa.mapper.GuardianLinkMapper;
import com.ems.teachmate.guardian.infrastructure.persistence.jpa.repository.JpaGuardianLinkRepository;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaGuardianLinkStore implements GuardianLinkStore {
  private final JpaGuardianLinkRepository repository;
  private final GuardianLinkMapper mapper;

  public GuardianLink save(GuardianLink l) {
    return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(l)));
  }

  public boolean insertActive(GuardianLink l) {
    return repository.insertActive(
            l.id(), l.parentAccountId(), l.studentAccountId(), l.invitationId(), l.linkedAt())
        == 1;
  }

  public List<GuardianLink> findActiveByParent(UUID id) {
    return repository
        .findByParentAccountIdAndStatusOrderByLinkedAtDescIdDesc(id, GuardianLinkStatus.ACTIVE)
        .stream()
        .map(mapper::toDomain)
        .toList();
  }

  public Optional<GuardianLink> findActiveByParentAndStudent(UUID p, UUID s) {
    return repository
        .findByParentAccountIdAndStudentAccountIdAndStatus(p, s, GuardianLinkStatus.ACTIVE)
        .map(mapper::toDomain);
  }

  public Optional<GuardianLink> findByIdAndParty(UUID id, UUID party) {
    return repository.findByIdAndParty(id, party).map(mapper::toDomain);
  }

  public Optional<GuardianLink> findByIdAndPartyForUpdate(UUID id, UUID party) {
    return repository.lockByIdAndParty(id, party).map(mapper::toDomain);
  }

  public List<GuardianLink> findHistoryByParent(UUID id) {
    return repository.findByParentAccountIdOrderByLinkedAtDescIdDesc(id).stream()
        .map(mapper::toDomain)
        .toList();
  }

  public List<GuardianLink> findAllByStudent(UUID id) {
    return repository.findByStudentAccountIdOrderByLinkedAtDescIdDesc(id).stream()
        .map(mapper::toDomain)
        .toList();
  }
}
