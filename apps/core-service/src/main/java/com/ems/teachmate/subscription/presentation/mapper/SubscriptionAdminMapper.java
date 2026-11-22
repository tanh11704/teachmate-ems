package com.ems.teachmate.subscription.presentation.mapper;

import com.ems.teachmate.subscription.application.port.in.SubscriptionAdministrationUseCase;
import com.ems.teachmate.subscription.application.query.SubscriptionChangeView;
import com.ems.teachmate.subscription.application.query.SubscriptionDetailView;
import com.ems.teachmate.subscription.domain.model.InvoiceStatus;
import com.ems.teachmate.subscription.domain.model.SubscriberKind;
import com.ems.teachmate.subscription.domain.model.Subscription;
import com.ems.teachmate.subscription.domain.model.SubscriptionInvoice;
import com.ems.teachmate.subscription.domain.model.SubscriptionStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface SubscriptionAdminMapper {
  default Summary summary(SubscriptionDetailView view) {
    Subscription value = view.subscription();
    return new Summary(
        value.id(),
        value.workspaceId(),
        view.planCode(),
        view.planName(),
        value.status(),
        view.effectiveStatus(),
        value.term().startsAt(),
        value.term().endsAt(),
        value.endedAt(),
        value.revision());
  }

  default Detail detail(SubscriptionDetailView view) {
    return view == null ? null : detail(summary(view), view.invoices(), view.changes());
  }

  @Mapping(target = ".", source = "summary")
  Detail detail(
      Summary summary, List<SubscriptionInvoice> invoices, List<SubscriptionChangeView> changes);

  Invoice invoice(SubscriptionInvoice invoice);

  default WorkspaceSubscriptions workspace(
      SubscriptionAdministrationUseCase.WorkspaceSubscriptions view) {
    return new WorkspaceSubscriptions(
        new Workspace(view.workspaceId(), view.kind()),
        detail(view.open()),
        view.history().stream().map(this::summary).toList());
  }

  record Workspace(UUID id, SubscriberKind kind) {}

  record WorkspaceSubscriptions(Workspace workspace, Detail open, List<Summary> history) {}

  record Summary(
      UUID id,
      UUID workspaceId,
      String planCode,
      String planName,
      SubscriptionStatus status,
      SubscriptionStatus effectiveStatus,
      Instant termStartsAt,
      Instant termEndsAt,
      Instant endedAt,
      int revision) {}

  record Detail(
      UUID id,
      UUID workspaceId,
      String planCode,
      String planName,
      SubscriptionStatus status,
      SubscriptionStatus effectiveStatus,
      Instant termStartsAt,
      Instant termEndsAt,
      Instant endedAt,
      int revision,
      List<Invoice> invoices,
      List<SubscriptionChangeView> changes) {}

  record Period(Instant startsAt, Instant endsAt) {}

  record Invoice(
      UUID id,
      UUID subscriptionId,
      Period period,
      InvoiceStatus status,
      Long amountVnd,
      String paymentReference,
      String note,
      UUID recordedBy,
      Instant recordedAt) {}
}
