package com.ems.teachmate.assessment.presentation;

import com.ems.teachmate.assessment.application.port.in.DiagnosticUseCase;
import com.ems.teachmate.assessment.application.query.DiagnosticContext;
import com.ems.teachmate.assessment.domain.Diagnostic;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("${teachmate.api.prefix}/diagnostics")
public class DiagnosticController {
  private final DiagnosticUseCase diagnostics;

  public DiagnosticController(DiagnosticUseCase diagnostics) {
    this.diagnostics = diagnostics;
  }

  @GetMapping("/context")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE')")
  DiagnosticContext context(@RequestAttribute("tenantContext") TenantContext tenant) {
    return diagnostics.context(tenant);
  }

  @GetMapping
  @PreAuthorize(
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE') or @tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_TAKE')")
  List<View> list(@RequestAttribute("tenantContext") TenantContext tenant) {
    return diagnostics.list(tenant).stream().map(View::from).toList();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE')")
  View start(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @Valid @RequestBody StartRequest request,
      @RequestHeader("Idempotency-Key") UUID requestId) {
    return View.from(
        diagnostics.start(
            tenant,
            request.classroomId(),
            request.studentEmail(),
            request.subject(),
            request.concepts(),
            request.scopeConfirmed(),
            request.questionIds(),
            requestId));
  }

  @PostMapping("/{id}/submissions")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_TAKE')")
  View submit(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID id,
      @Valid @RequestBody SubmitRequest request) {
    return View.from(diagnostics.submit(tenant, id, request.answers()));
  }

  record StartRequest(
      @NotNull UUID classroomId,
      @NotNull @AssertTrue Boolean scopeConfirmed,
      @NotNull @Size(min = 1, max = 36) List<@NotNull UUID> questionIds,
      @NotBlank @Email @Size(max = 254) String studentEmail,
      @NotBlank @Size(max = 120) String subject,
      @NotNull @Size(min = 1, max = 12) List<@NotBlank @Size(max = 120) String> concepts) {}

  record SubmitRequest(@NotNull @Size(min = 1, max = 36) Map<UUID, @NotBlank String> answers) {}

  public record ItemView(
      UUID id, String content, List<String> concepts, List<Diagnostic.Option> options) {
    static ItemView from(Diagnostic.Item item) {
      return new ItemView(item.id(), item.content(), item.concepts(), item.options());
    }
  }

  public record View(
      UUID id,
      UUID studentId,
      String studentEmail,
      String subject,
      List<String> concepts,
      List<ItemView> items,
      UUID classroomId,
      UUID scopeConfirmedBy,
      Instant scopeConfirmedAt,
      List<Diagnostic.Evidence> evidence,
      Instant createdAt,
      Instant completedAt) {
    static View from(Diagnostic d) {
      return new View(
          d.id(),
          d.studentId(),
          d.studentEmail(),
          d.subject(),
          d.concepts(),
          d.items().stream().map(ItemView::from).toList(),
          d.classroomId(),
          d.scopeConfirmedBy(),
          d.scopeConfirmedAt(),
          d.evidence(),
          d.createdAt(),
          d.completedAt());
    }
  }
}
