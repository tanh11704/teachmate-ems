package com.ems.teachmate.subscription.application.query;

import com.ems.teachmate.subscription.domain.model.Subscription;
import com.ems.teachmate.subscription.domain.model.SubscriptionInvoice;
import com.ems.teachmate.subscription.domain.model.SubscriptionStatus;
import java.util.List;

public record SubscriptionDetailView(
    Subscription subscription,
    String planCode,
    String planName,
    SubscriptionStatus effectiveStatus,
    List<SubscriptionInvoice> invoices,
    List<SubscriptionChangeView> changes) {}
