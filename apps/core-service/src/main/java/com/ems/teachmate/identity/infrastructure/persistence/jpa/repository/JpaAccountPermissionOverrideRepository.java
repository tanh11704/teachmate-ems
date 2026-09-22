package com.ems.teachmate.identity.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.AccountPermissionOverrideEntity;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.AccountPermissionOverrideId;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaAccountPermissionOverrideRepository
    extends JpaRepository<AccountPermissionOverrideEntity, AccountPermissionOverrideId> {
  List<AccountPermissionOverrideEntity> findAllByIdAccountIdAndIdWorkspaceIdOrderByIdPermissionCode(
      UUID accountId, UUID workspaceId);

  void deleteAllByIdAccountIdAndIdWorkspaceId(UUID accountId, UUID workspaceId);
}
