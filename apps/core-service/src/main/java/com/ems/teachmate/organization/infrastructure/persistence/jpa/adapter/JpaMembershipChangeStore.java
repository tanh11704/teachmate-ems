package com.ems.teachmate.organization.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.organization.application.port.out.MembershipChangeStore;
import com.ems.teachmate.organization.domain.model.MembershipChange;
import com.ems.teachmate.organization.infrastructure.persistence.jpa.mapper.MembershipChangeMapper;
import com.ems.teachmate.organization.infrastructure.persistence.jpa.repository.JpaMembershipChangeRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaMembershipChangeStore implements MembershipChangeStore {
  private final JpaMembershipChangeRepository repository;
  private final MembershipChangeMapper mapper;

  public MembershipChange append(MembershipChange change) {
    return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(change)));
  }

  public List<MembershipChange> findByMembership(UUID workspaceId, UUID membershipId) {
    return repository
        .findByWorkspaceIdAndMembershipIdOrderByChangedAtDesc(workspaceId, membershipId)
        .stream()
        .map(mapper::toDomain)
        .toList();
  }
}
