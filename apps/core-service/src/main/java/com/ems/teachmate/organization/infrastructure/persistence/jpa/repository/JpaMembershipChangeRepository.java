package com.ems.teachmate.organization.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.organization.infrastructure.persistence.jpa.entity.MembershipChangeEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaMembershipChangeRepository extends JpaRepository<MembershipChangeEntity, UUID> {
  List<MembershipChangeEntity> findByWorkspaceIdAndMembershipIdOrderByChangedAtDesc(
      UUID workspaceId, UUID membershipId);
}
