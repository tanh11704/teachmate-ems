package com.ems.teachmate.identity.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.identity.domain.model.Portal;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.RoleEntity;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface JpaRoleRepository extends JpaRepository<RoleEntity, String> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<RoleEntity> findWithLockByCode(String code);

  boolean existsByCodeAndPortal(String code, Portal portal);
}
