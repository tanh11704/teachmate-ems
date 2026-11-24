package com.ems.teachmate.subscription.application.port.in;

import com.ems.teachmate.subscription.application.command.StartSubscriptionCommand;
import com.ems.teachmate.subscription.application.command.TransitionSubscriptionCommand;
import com.ems.teachmate.subscription.application.query.SubscriptionDetailView;
import com.ems.teachmate.subscription.domain.model.SubscriberKind;
import java.util.List;
import java.util.UUID;

public interface SubscriptionAdministrationUseCase {
  record WorkspaceSubscriptions(
      UUID workspaceId,
      SubscriberKind kind,
      SubscriptionDetailView open,
      List<SubscriptionDetailView> history) {}

  WorkspaceSubscriptions workspaceSubscriptions(UUID workspaceId);

  SubscriptionDetailView detail(UUID subscriptionId);

  SubscriptionDetailView start(StartSubscriptionCommand command, UUID actor);

  SubscriptionDetailView transition(TransitionSubscriptionCommand command, UUID actor);

  SubscriptionDetailView recordPayment(
      UUID subscriptionId, UUID invoiceId, String reference, Long amount, String note, UUID actor);

  SubscriptionDetailView voidInvoice(
      UUID subscriptionId, UUID invoiceId, String reason, UUID actor);

  void expireDue(UUID subscriptionId);
}
