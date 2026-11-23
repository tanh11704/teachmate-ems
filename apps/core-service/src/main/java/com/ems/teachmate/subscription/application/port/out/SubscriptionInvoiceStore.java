package com.ems.teachmate.subscription.application.port.out;

import com.ems.teachmate.subscription.domain.model.SubscriptionInvoice;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubscriptionInvoiceStore {
  void insert(SubscriptionInvoice invoice, Instant now);

  void update(SubscriptionInvoice invoice);

  List<SubscriptionInvoice> findBySubscription(UUID subscriptionId);

  Optional<SubscriptionInvoice> findById(UUID id);
}
