package com.ems.teachmate.audit.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.audit.infrastructure.persistence.jpa.entity.AuditEntryEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaAuditEntryRepository extends JpaRepository<AuditEntryEntity, UUID> {}
