package com.ems.teachmate.subscription.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity.PlanChangeEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaPlanChangeRepository extends JpaRepository<PlanChangeEntity, UUID> {}
