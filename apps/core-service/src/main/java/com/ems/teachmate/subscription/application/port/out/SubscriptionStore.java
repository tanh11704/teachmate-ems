package com.ems.teachmate.subscription.application.port.out;

import com.ems.teachmate.subscription.domain.model.Subscription;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubscriptionStore {
  Optional<Subscription> findOpenByWorkspace(UUID workspaceId);

  Optional<Subscription> findById(UUID id);

  List<Subscription> findByWorkspace(UUID workspaceId);

  void insert(Subscription subscription, UUID actor, Instant now);

  void update(Subscription subscription, int expectedRevision, Instant now);

  List<UUID> findOpenEndedBefore(Instant at, int limit);
}
