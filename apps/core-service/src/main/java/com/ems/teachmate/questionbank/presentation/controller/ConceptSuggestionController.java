package com.ems.teachmate.questionbank.presentation.controller;

import com.ems.teachmate.questionbank.application.port.in.ConceptSuggestionUseCase;
import com.ems.teachmate.questionbank.application.port.in.ConceptSuggestionUseCase.ConfirmConceptSuggestionsResult;
import com.ems.teachmate.questionbank.application.query.ConceptSuggestionQueueView;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${teachmate.api.prefix}/question-imports")
public class ConceptSuggestionController {
  private final ConceptSuggestionUseCase suggestions;

  public ConceptSuggestionController(ConceptSuggestionUseCase suggestions) {
    this.suggestions = suggestions;
  }

  @GetMapping("/{importId}/concept-suggestions")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  ConceptSuggestionQueueView queue(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID importId) {
    return suggestions.queue(tenant, importId);
  }

  @PostMapping("/{importId}/concept-suggestions/generate")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  ConceptSuggestionQueueView generate(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID importId,
      @Valid @RequestBody GenerateRequest request) {
    return suggestions.generate(
        tenant, importId, request.subjectId(), request.source() == Source.PLATFORM);
  }

  @PostMapping("/{importId}/concept-suggestions/confirmations")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  ConfirmConceptSuggestionsResult confirm(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID importId,
      @Valid @RequestBody ConfirmRequest request) {
    return suggestions.confirm(tenant, importId, request.suggestionIds());
  }

  @PutMapping("/{importId}/candidates/{candidateIndex}/concept-mapping")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  ConceptSuggestionQueueView reviewCandidate(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID importId,
      @PathVariable @Min(0) int candidateIndex,
      @Valid @RequestBody ReviewRequest request) {
    return suggestions.reviewCandidate(
        tenant, importId, candidateIndex, request.conceptIds(), request.primaryConceptId());
  }

  enum Source {
    WORKSPACE,
    PLATFORM
  }

  record GenerateRequest(
      @NotNull(message = "Vui lòng chọn môn học.") UUID subjectId,
      @NotNull(message = "Vui lòng chọn nguồn chương trình.") Source source) {}

  record ConfirmRequest(
      @NotEmpty(message = "Vui lòng chọn ít nhất một gợi ý.")
          @Size(
              max = ConceptSuggestionUseCase.MAX_CONFIRMATION_IDS,
              message = "Chỉ được chọn tối đa 100 gợi ý.")
          List<@NotNull UUID> suggestionIds) {}

  record ReviewRequest(
      @NotEmpty(message = "Vui lòng chọn ít nhất một khái niệm.")
          @Size(max = Question.MAX_CONCEPT_MAPPINGS, message = "Chỉ được chọn tối đa 12 khái niệm.")
          List<@NotNull UUID> conceptIds,
      UUID primaryConceptId) {}
}
