package com.ems.teachmate.subscription.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity.SubscriptionChangeEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaSubscriptionChangeRepository
    extends JpaRepository<SubscriptionChangeEntity, UUID> {
  List<SubscriptionChangeEntity> findBySubscriptionIdOrderByChangedAtDescIdDesc(
      UUID subscriptionId);
}
