package com.ems.teachmate.subscription.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.subscription.application.port.out.SubscriptionInvoiceStore;
import com.ems.teachmate.subscription.domain.exception.InvoiceTransitionException;
import com.ems.teachmate.subscription.domain.model.InvoiceStatus;
import com.ems.teachmate.subscription.domain.model.SubscriptionInvoice;
import com.ems.teachmate.subscription.domain.model.SubscriptionTerm;
import com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity.SubscriptionInvoiceEntity;
import com.ems.teachmate.subscription.infrastructure.persistence.jpa.repository.JpaSubscriptionInvoiceRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JpaSubscriptionInvoiceStore implements SubscriptionInvoiceStore {
  private final JpaSubscriptionInvoiceRepository repository;
  private final EntityManager entities;

  public JpaSubscriptionInvoiceStore(
      JpaSubscriptionInvoiceRepository repository, EntityManager entities) {
    this.repository = repository;
    this.entities = entities;
  }

  @Transactional
  public void insert(SubscriptionInvoice value, Instant now) {
    entities.persist(entity(value, now));
    entities.flush();
  }

  public void update(SubscriptionInvoice value) {
    if (repository.updatePending(entity(value, null)) == 0) {
      throw new InvoiceTransitionException();
    }
  }

  public Optional<SubscriptionInvoice> findById(UUID id) {
    return repository.findById(id).map(this::domain);
  }

  public List<SubscriptionInvoice> findBySubscription(UUID subscriptionId) {
    return repository.findBySubscriptionIdOrderByPeriodStartsAtDescIdDesc(subscriptionId).stream()
        .map(this::domain)
        .toList();
  }

  private SubscriptionInvoiceEntity entity(SubscriptionInvoice i, Instant now) {
    return new SubscriptionInvoiceEntity(
        i.id(),
        i.subscriptionId(),
        i.period().startsAt(),
        i.period().endsAt(),
        i.status().name(),
        i.amountVnd(),
        i.paymentReference(),
        i.note() == null || i.note().isBlank() ? null : i.note(),
        i.recordedBy(),
        i.recordedAt(),
        now == null ? null : now.truncatedTo(ChronoUnit.MICROS));
  }

  private SubscriptionInvoice domain(SubscriptionInvoiceEntity e) {
    return new SubscriptionInvoice(
        e.getId(),
        e.getSubscriptionId(),
        new SubscriptionTerm(e.getPeriodStartsAt(), e.getPeriodEndsAt()),
        InvoiceStatus.valueOf(e.getStatus()),
        e.getAmountVnd(),
        e.getPaymentReference(),
        e.getNote(),
        e.getRecordedBy(),
        e.getRecordedAt());
  }
}
