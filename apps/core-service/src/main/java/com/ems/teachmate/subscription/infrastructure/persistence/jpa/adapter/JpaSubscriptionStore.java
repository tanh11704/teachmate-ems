package com.ems.teachmate.subscription.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.subscription.application.port.out.SubscriptionStore;
import com.ems.teachmate.subscription.domain.exception.SubscriptionAlreadyOpenException;
import com.ems.teachmate.subscription.domain.exception.SubscriptionRevisionConflictException;
import com.ems.teachmate.subscription.domain.model.SubscriberKind;
import com.ems.teachmate.subscription.domain.model.Subscription;
import com.ems.teachmate.subscription.domain.model.SubscriptionStatus;
import com.ems.teachmate.subscription.domain.model.SubscriptionTerm;
import com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity.SubscriptionEntity;
import com.ems.teachmate.subscription.infrastructure.persistence.jpa.repository.JpaSubscriptionRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JpaSubscriptionStore implements SubscriptionStore {
  private final JpaSubscriptionRepository repository;
  private final EntityManager entities;

  public JpaSubscriptionStore(JpaSubscriptionRepository repository, EntityManager entities) {
    this.repository = repository;
    this.entities = entities;
  }

  public Optional<Subscription> findById(UUID id) {
    return repository.findById(id).map(this::domain);
  }

  public Optional<Subscription> findOpenByWorkspace(UUID workspaceId) {
    return repository.findOpen(workspaceId).map(this::domain);
  }

  public List<Subscription> findByWorkspace(UUID workspaceId) {
    return repository.findByWorkspaceIdOrderByCreatedAtDescIdDesc(workspaceId).stream()
        .map(this::domain)
        .toList();
  }

  public List<UUID> findOpenEndedBefore(Instant at, int limit) {
    return repository.findEnded(at.truncatedTo(ChronoUnit.MICROS), PageRequest.of(0, limit));
  }

  @Transactional
  public void insert(Subscription value, UUID actor, Instant now) {
    try {
      entities.persist(entity(value, actor, now));
      entities.flush();
    } catch (RuntimeException failure) {
      for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
        if (cause instanceof ConstraintViolationException violation
            && "ux_subscriptions_open".equals(violation.getConstraintName())) {
          throw new SubscriptionAlreadyOpenException(failure);
        }
      }
      throw failure;
    }
  }

  public void update(Subscription value, int expectedRevision, Instant now) {
    if (repository.updateRevision(entity(value, null, now), expectedRevision) == 0) {
      throw new SubscriptionRevisionConflictException();
    }
  }

  private SubscriptionEntity entity(Subscription s, UUID actor, Instant now) {
    Instant at = now.truncatedTo(ChronoUnit.MICROS);
    return new SubscriptionEntity(
        s.id(),
        s.workspaceId(),
        s.kind().name(),
        s.planId(),
        s.status().name(),
        s.term().startsAt(),
        s.term().endsAt(),
        s.endedAt(),
        s.revision(),
        actor,
        at,
        at);
  }

  private Subscription domain(SubscriptionEntity e) {
    return Subscription.restore(
        e.getId(),
        e.getWorkspaceId(),
        SubscriberKind.valueOf(e.getSubscriberKind()),
        e.getPlanId(),
        SubscriptionStatus.valueOf(e.getStatus()),
        new SubscriptionTerm(e.getTermStartsAt(), e.getTermEndsAt()),
        e.getEndedAt(),
        e.getRevision());
  }
}
