package com.ems.teachmate.organization.application.port.out;

import com.ems.teachmate.organization.domain.model.MembershipChange;
import java.util.List;
import java.util.UUID;

public interface MembershipChangeStore {
  MembershipChange append(MembershipChange change);

  List<MembershipChange> findByMembership(UUID workspaceId, UUID membershipId);
}
