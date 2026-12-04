package com.ems.teachmate.subscription.application.service;

import com.ems.teachmate.audit.application.command.RecordAuditCommand;
import com.ems.teachmate.audit.application.port.in.AuditTrailRecorder;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.subscription.application.command.StartSubscriptionCommand;
import com.ems.teachmate.subscription.application.command.TransitionSubscriptionCommand;
import com.ems.teachmate.subscription.application.port.in.SubscriptionAdministrationUseCase;
import com.ems.teachmate.subscription.application.port.out.PlanStore;
import com.ems.teachmate.subscription.application.port.out.SubscriptionChangeLog;
import com.ems.teachmate.subscription.application.port.out.SubscriptionInvoiceStore;
import com.ems.teachmate.subscription.application.port.out.SubscriptionStore;
import com.ems.teachmate.subscription.application.query.SubscriptionDetailView;
import com.ems.teachmate.subscription.domain.exception.InvoiceNotFoundException;
import com.ems.teachmate.subscription.domain.exception.PlanNotFoundException;
import com.ems.teachmate.subscription.domain.exception.SubscriptionAlreadyOpenException;
import com.ems.teachmate.subscription.domain.exception.SubscriptionNotApplicableException;
import com.ems.teachmate.subscription.domain.exception.SubscriptionNotFoundException;
import com.ems.teachmate.subscription.domain.model.InvoiceStatus;
import com.ems.teachmate.subscription.domain.model.Plan;
import com.ems.teachmate.subscription.domain.model.SubscriberKind;
import com.ems.teachmate.subscription.domain.model.Subscription;
import com.ems.teachmate.subscription.domain.model.SubscriptionChangeType;
import com.ems.teachmate.subscription.domain.model.SubscriptionInvoice;
import com.ems.teachmate.subscription.domain.model.SubscriptionTransition;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class SubscriptionAdministrationService implements SubscriptionAdministrationUseCase {
  private static final UUID SYSTEM = UUID.fromString("00000000-0000-4000-8000-000000000002");
  private final SubscriptionStore store;
  private final SubscriptionInvoiceStore invoices;
  private final SubscriptionChangeLog changes;
  private final PlanStore plans;
  private final AccountLookupUseCase accounts;
  private final Clock clock;
  private final AuditTrailRecorder recorder;

  public SubscriptionAdministrationService(
      SubscriptionStore store,
      SubscriptionInvoiceStore invoices,
      SubscriptionChangeLog changes,
      PlanStore plans,
      AccountLookupUseCase accounts,
      Clock clock,
      AuditTrailRecorder recorder) {
    this.store = store;
    this.invoices = invoices;
    this.changes = changes;
    this.plans = plans;
    this.accounts = accounts;
    this.clock = clock;
    this.recorder = recorder;
  }

  @Transactional(readOnly = true)
  public WorkspaceSubscriptions workspaceSubscriptions(UUID workspaceId) {
    SubscriberKind kind = kind(workspaceId);
    Instant now = now();
    return new WorkspaceSubscriptions(
        workspaceId,
        kind,
        store.findOpenByWorkspace(workspaceId).map(s -> view(s, now)).orElse(null),
        store.findByWorkspace(workspaceId).stream().map(s -> view(s, now)).toList());
  }

  @Transactional(readOnly = true)
  public SubscriptionDetailView detail(UUID subscriptionId) {
    return view(subscription(subscriptionId), now());
  }

  public SubscriptionDetailView start(StartSubscriptionCommand command, UUID actor) {
    Instant now = now();
    SubscriberKind kind = kind(command.workspaceId());
    Plan plan = plans.findByCode(command.planCode()).orElseThrow(PlanNotFoundException::new);
    plan.audience().requireAppliesTo(kind);
    store
        .findOpenByWorkspace(command.workspaceId())
        .ifPresent(
            old -> {
              if (!old.term().hasEndedAt(now)) {
                throw new SubscriptionAlreadyOpenException(null);
              }
              expire(old, now);
            });
    UUID id = UUID.randomUUID();
    Subscription.Opened opened =
        switch (command.action()) {
          case TRIAL ->
              Subscription.startTrial(
                  id,
                  command.workspaceId(),
                  kind,
                  plan.id(),
                  command.termEndsAt(),
                  command.reason(),
                  now);
          case ACTIVATE ->
              Subscription.activateNew(
                  id,
                  command.workspaceId(),
                  kind,
                  plan.id(),
                  command.termEndsAt(),
                  command.reason(),
                  now);
        };
    Subscription value = opened.subscription();
    store.insert(value, actor, now);
    SubscriptionInvoice invoice =
        command.action() == StartSubscriptionCommand.Action.ACTIVATE ? pending(value, now) : null;
    recordChange(
        id, value.workspaceId(), actor, opened.transition(), null, snapshot(value, invoice));
    return view(value, now);
  }

  public SubscriptionDetailView transition(TransitionSubscriptionCommand command, UUID actor) {
    Subscription value = subscription(command.subscriptionId());
    Instant now = now();
    Map<String, Object> previous = snapshot(value, null);
    SubscriptionTransition transition =
        switch (command.type()) {
          case ACTIVATE ->
              value.activate(
                  command.termEndsAt(), command.expectedRevision(), command.reason(), now);
          case RENEW ->
              value.renew(command.termEndsAt(), command.expectedRevision(), command.reason(), now);
          case PAUSE -> value.pause(command.expectedRevision(), command.reason(), now);
          case RESUME -> value.resume(command.expectedRevision(), command.reason(), now);
          case CANCEL -> value.cancel(command.expectedRevision(), command.reason(), now);
        };
    store.update(value, command.expectedRevision(), now);
    SubscriptionInvoice invoice =
        switch (command.type()) {
          case ACTIVATE, RENEW -> pending(value, now);
          default -> null;
        };
    recordChange(
        value.id(), value.workspaceId(), actor, transition, previous, snapshot(value, invoice));
    return view(value, now);
  }

  public SubscriptionDetailView recordPayment(
      UUID subscriptionId, UUID invoiceId, String reference, Long amount, String note, UUID actor) {
    Subscription value = subscription(subscriptionId);
    SubscriptionInvoice before = invoice(value, invoiceId);
    Instant now = now();
    String reason = note == null || note.isBlank() ? null : note.trim();
    SubscriptionInvoice after = before.recordPayment(reference, amount, reason, actor, now);
    return settle(
        value,
        before,
        after,
        SubscriptionChangeType.PAYMENT_RECORDED,
        reason == null ? "Ghi nhận thanh toán" : reason,
        actor,
        now);
  }

  public SubscriptionDetailView voidInvoice(
      UUID subscriptionId, UUID invoiceId, String reason, UUID actor) {
    Subscription value = subscription(subscriptionId);
    SubscriptionInvoice before = invoice(value, invoiceId);
    Instant now = now();
    return settle(
        value,
        before,
        before.voidInvoice(reason, actor, now),
        SubscriptionChangeType.INVOICE_VOIDED,
        reason,
        actor,
        now);
  }

  private SubscriptionDetailView settle(
      Subscription value,
      SubscriptionInvoice before,
      SubscriptionInvoice after,
      SubscriptionChangeType type,
      String reason,
      UUID actor,
      Instant now) {
    invoices.update(after);
    SubscriptionTransition transition =
        new SubscriptionTransition(type, value.status(), value.status(), reason, now);
    recordChange(
        value.id(),
        value.workspaceId(),
        actor,
        transition,
        snapshot(value, before),
        snapshot(value, after));
    return view(value, now);
  }

  public void expireDue(UUID subscriptionId) {
    Subscription value = subscription(subscriptionId);
    Instant now = now();
    if (value.status().isOpen() && value.term().hasEndedAt(now)) {
      expire(value, now);
    }
  }

  private void expire(Subscription value, Instant now) {
    int revision = value.revision();
    Map<String, Object> previous = snapshot(value, null);
    SubscriptionTransition transition = value.expire(revision, "Hết hạn tự động", now);
    store.update(value, revision, now);
    recordChange(
        value.id(), value.workspaceId(), SYSTEM, transition, previous, snapshot(value, null));
  }

  private SubscriptionInvoice pending(Subscription value, Instant now) {
    SubscriptionInvoice invoice =
        new SubscriptionInvoice(
            UUID.randomUUID(),
            value.id(),
            value.term(),
            InvoiceStatus.PENDING,
            null,
            null,
            null,
            null,
            null);
    invoices.insert(invoice, now);
    return invoice;
  }

  private Map<String, Object> snapshot(Subscription value, SubscriptionInvoice invoice) {
    Map<String, Object> snapshot =
        new LinkedHashMap<>(
            Map.of(
                "status",
                value.status(),
                "term",
                value.term(),
                "planCode",
                plans
                    .findById(value.planId())
                    .orElseThrow(PlanNotFoundException::new)
                    .code()
                    .value()));
    if (invoice != null) {
      snapshot.put("invoice", invoice);
    }
    return snapshot;
  }

  private SubscriptionDetailView view(Subscription value, Instant now) {
    Plan plan = plans.findById(value.planId()).orElseThrow(PlanNotFoundException::new);
    return new SubscriptionDetailView(
        value,
        plan.code().value(),
        plan.name(),
        value.effectiveStatusAt(now),
        invoices.findBySubscription(value.id()),
        changes.findBySubscription(value.id()));
  }

  private Subscription subscription(UUID id) {
    return store.findById(id).orElseThrow(SubscriptionNotFoundException::new);
  }

  private SubscriptionInvoice invoice(Subscription value, UUID id) {
    return invoices
        .findById(id)
        .filter(i -> i.subscriptionId().equals(value.id()))
        .orElseThrow(InvoiceNotFoundException::new);
  }

  private SubscriberKind kind(UUID workspaceId) {
    return accounts
        .workspaceType(workspaceId)
        .map(
            type ->
                switch (type) {
                  case PERSONAL -> SubscriberKind.PERSONAL;
                  case ORGANIZATION -> SubscriberKind.ORGANIZATION;
                  default -> throw new SubscriptionNotApplicableException();
                })
        .orElseThrow(SubscriptionNotApplicableException::new);
  }

  private Instant now() {
    return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
  }

  private void recordChange(
      UUID id,
      UUID workspace,
      UUID actor,
      SubscriptionTransition transition,
      Map<String, Object> before,
      Map<String, Object> after) {
    changes.record(id, workspace, actor, transition, before, after);
    recorder.record(
        new RecordAuditCommand(
            AuditSource.SUBSCRIPTION,
            transition.changeType().name(),
            actor,
            workspace,
            "SUBSCRIPTION",
            id.toString(),
            transition.reason(),
            before,
            after,
            transition.at()));
  }
}
