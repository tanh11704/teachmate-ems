package com.ems.teachmate.subscription.presentation.controller;

import com.ems.teachmate.subscription.application.command.StartSubscriptionCommand;
import com.ems.teachmate.subscription.application.command.TransitionSubscriptionCommand;
import com.ems.teachmate.subscription.application.port.in.SubscriptionAdministrationUseCase;
import com.ems.teachmate.subscription.domain.model.PlanCode;
import com.ems.teachmate.subscription.presentation.mapper.SubscriptionAdminMapper;
import com.ems.teachmate.subscription.presentation.mapper.SubscriptionAdminMapper.Detail;
import com.ems.teachmate.subscription.presentation.mapper.SubscriptionAdminMapper.WorkspaceSubscriptions;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${teachmate.api.prefix}/subscription")
@PreAuthorize("hasAuthority('PERMISSION_SYSTEM_MANAGE')")
public class SubscriptionAdminController {
  private final SubscriptionAdministrationUseCase service;
  private final SubscriptionAdminMapper mapper;

  public SubscriptionAdminController(
      SubscriptionAdministrationUseCase service, SubscriptionAdminMapper mapper) {
    this.service = service;
    this.mapper = mapper;
  }

  @GetMapping("/workspaces/{workspaceId}/subscriptions")
  WorkspaceSubscriptions workspace(@PathVariable UUID workspaceId) {
    return mapper.workspace(service.workspaceSubscriptions(workspaceId));
  }

  @GetMapping("/subscriptions/{subscriptionId}")
  Detail detail(@PathVariable UUID subscriptionId) {
    return mapper.detail(service.detail(subscriptionId));
  }

  @PostMapping("/workspaces/{workspaceId}/subscriptions")
  @ResponseStatus(HttpStatus.CREATED)
  Detail start(
      @PathVariable UUID workspaceId,
      @Valid @RequestBody StartRequest body,
      @AuthenticationPrincipal Jwt jwt) {
    return mapper.detail(
        service.start(
            new StartSubscriptionCommand(
                workspaceId,
                body.action(),
                new PlanCode(body.planCode()),
                time(body.termEndsAt()),
                body.reason()),
            UUID.fromString(jwt.getSubject())));
  }

  @PostMapping("/subscriptions/{subscriptionId}/transitions")
  Detail transition(
      @PathVariable UUID subscriptionId,
      @Valid @RequestBody TransitionRequest body,
      @AuthenticationPrincipal Jwt jwt) {
    return mapper.detail(
        service.transition(
            new TransitionSubscriptionCommand(
                subscriptionId,
                body.type(),
                body.expectedRevision(),
                body.reason(),
                time(body.termEndsAt())),
            UUID.fromString(jwt.getSubject())));
  }

  @PostMapping("/subscriptions/{subscriptionId}/invoices/{invoiceId}/payment")
  Detail payment(
      @PathVariable UUID subscriptionId,
      @PathVariable UUID invoiceId,
      @Valid @RequestBody PaymentRequest body,
      @AuthenticationPrincipal Jwt jwt) {
    return mapper.detail(
        service.recordPayment(
            subscriptionId,
            invoiceId,
            body.paymentReference(),
            body.amountVnd(),
            body.note(),
            UUID.fromString(jwt.getSubject())));
  }

  @PostMapping("/subscriptions/{subscriptionId}/invoices/{invoiceId}/void")
  Detail voidInvoice(
      @PathVariable UUID subscriptionId,
      @PathVariable UUID invoiceId,
      @Valid @RequestBody VoidRequest body,
      @AuthenticationPrincipal Jwt jwt) {
    return mapper.detail(
        service.voidInvoice(
            subscriptionId, invoiceId, body.reason(), UUID.fromString(jwt.getSubject())));
  }

  private static Instant time(Instant value) {
    return value == null ? null : value.truncatedTo(ChronoUnit.MICROS);
  }

  public record StartRequest(
      @NotNull StartSubscriptionCommand.Action action,
      @NotNull String planCode,
      Instant termEndsAt,
      @NotBlank @Size(max = 500) String reason) {}

  public record TransitionRequest(
      @NotNull TransitionSubscriptionCommand.Type type,
      @NotNull @Min(0) Integer expectedRevision,
      @NotBlank @Size(max = 500) String reason,
      Instant termEndsAt) {}

  public record PaymentRequest(
      @NotBlank @Size(max = 100) String paymentReference,
      @Min(0) Long amountVnd,
      @Size(max = 500) String note) {}

  public record VoidRequest(@NotBlank @Size(max = 500) String reason) {}
}
