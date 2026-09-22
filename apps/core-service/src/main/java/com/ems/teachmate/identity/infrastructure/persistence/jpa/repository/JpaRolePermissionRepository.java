package com.ems.teachmate.identity.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.RolePermissionEntity;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.RolePermissionId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaRolePermissionRepository
    extends JpaRepository<RolePermissionEntity, RolePermissionId> {
  List<RolePermissionEntity> findAllByIdRoleCodeOrderByIdPermissionCode(String roleCode);

  void deleteAllByIdRoleCode(String roleCode);
}
