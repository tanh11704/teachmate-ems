package com.ems.teachmate.identity.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.PlatformAdminActionEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaPlatformAdminActionRepository
    extends JpaRepository<PlatformAdminActionEntity, UUID> {}
