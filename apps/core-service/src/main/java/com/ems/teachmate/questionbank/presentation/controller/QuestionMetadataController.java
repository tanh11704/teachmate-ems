package com.ems.teachmate.questionbank.presentation.controller;

import com.ems.teachmate.platform.presentation.ApiResponse;
import com.ems.teachmate.platform.presentation.IdempotentCreate;
import com.ems.teachmate.questionbank.application.command.QuestionHandoverCommand;
import com.ems.teachmate.questionbank.application.command.SaveQuestionCommand;
import com.ems.teachmate.questionbank.application.command.TransitionQuestionCommand;
import com.ems.teachmate.questionbank.application.port.in.GetQuestionUsageStatistics;
import com.ems.teachmate.questionbank.application.port.in.QuestionMetadataUseCase;
import com.ems.teachmate.questionbank.application.port.in.QuestionSnapshotUseCase;
import com.ems.teachmate.questionbank.application.query.QuestionAuditView;
import com.ems.teachmate.questionbank.application.query.QuestionHandoverTarget;
import com.ems.teachmate.questionbank.application.query.QuestionPageView;
import com.ems.teachmate.questionbank.application.query.QuestionRevisionView;
import com.ems.teachmate.questionbank.application.query.QuestionView;
import com.ems.teachmate.questionbank.domain.model.AnswerItem;
import com.ems.teachmate.questionbank.domain.model.CognitiveLevel;
import com.ems.teachmate.questionbank.domain.model.EmpiricalDifficulty;
import com.ems.teachmate.questionbank.domain.model.QuestionExposure;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionQuality;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.questionbank.domain.model.QuestionVisibility;
import com.ems.teachmate.questionbank.presentation.mapper.QuestionRevisionViewMapper;
import com.ems.teachmate.tenancy.domain.TenantContext;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${teachmate.api.prefix}/questions")
@RequiredArgsConstructor
public class QuestionMetadataController {
  private static final String HANDOVER_ACCESS =
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_READ')"
          + " and @tenantAuthorization.hasPermission(authentication, #tenant, 'MEMBERSHIP_MANAGE')";
  private final IdempotentCreate idempotency;
  private final QuestionMetadataUseCase questions;
  private final QuestionSnapshotUseCase snapshots;
  private final GetQuestionUsageStatistics usageStatistics;
  private final QuestionRevisionViewMapper revisionMapper;

  @GetMapping
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_READ')")
  QuestionPageView search(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestParam(required = false) @Size(max = 200) String q,
      @RequestParam(required = false) @Size(max = 120) String subject,
      @RequestParam(required = false) @Size(max = 120) String concept,
      @RequestParam(required = false) UUID conceptId,
      @RequestParam(required = false) EmpiricalDifficulty difficulty,
      @RequestParam(required = false) CognitiveLevel cognitiveLevel,
      @RequestParam(required = false) QuestionLifecycle lifecycle,
      @RequestParam(required = false) QuestionQuality quality,
      @RequestParam(required = false) QuestionExposure exposure,
      @RequestParam(required = false) QuestionVisibility visibility,
      @RequestParam(defaultValue = "false") boolean handoverOnly,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return questions.search(
        tenant,
        q,
        subject,
        concept,
        conceptId,
        difficulty,
        cognitiveLevel,
        lifecycle,
        quality,
        exposure,
        visibility,
        handoverOnly,
        page,
        size);
  }

  @GetMapping("/{questionId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_READ')")
  QuestionView get(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID questionId) {
    return questions.get(tenant, questionId);
  }

  @DeleteMapping("/{questionId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  void delete(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID questionId,
      @RequestParam @Min(1) int expectedVersion) {
    questions.delete(tenant, questionId, expectedVersion);
  }

  @GetMapping("/{questionId}/audit")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_READ')")
  List<QuestionAuditView> audit(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID questionId) {
    return questions.audit(tenant, questionId);
  }

  @GetMapping("/{questionId}/versions/{version}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_READ')")
  QuestionRevisionView revision(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID questionId,
      @PathVariable @Min(1) int version) {
    return revisionMapper.toView(
        snapshots.revision(tenant, questionId, version),
        snapshots.revisionConcepts(tenant, questionId, version));
  }

  @GetMapping("/{questionId}/versions/{version}/usage-statistics")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_READ')")
  GetQuestionUsageStatistics.Statistics usageStatistics(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID questionId,
      @PathVariable @Min(1) int version) {
    return usageStatistics.get(tenant, questionId, version);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  ApiResponse<?> create(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestHeader("Idempotency-Key") String key,
      @Valid @RequestBody SaveQuestionRequest request) {
    questions.requireCreateAccess(tenant, request.visibility());
    return idempotency.execute(
        tenant,
        "questionbank.create",
        key,
        request,
        "CONTENT_AUTHOR",
        () -> questions.create(request.command(tenant, null)));
  }

  @PatchMapping("/{questionId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  QuestionView update(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID questionId,
      @Valid @RequestBody SaveQuestionRequest request) {
    return questions.update(request.command(tenant, questionId));
  }

  @PostMapping("/{questionId}/lifecycle-transitions")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_READ')")
  QuestionView transition(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID questionId,
      @Valid @RequestBody TransitionQuestionRequest request) {
    return questions.transition(
        new TransitionQuestionCommand(
            tenant, questionId, request.targetLifecycle(), request.expectedVersion()));
  }

  @GetMapping("/{questionId}/handover-targets")
  @PreAuthorize(HANDOVER_ACCESS)
  List<QuestionHandoverTarget> handoverTargets(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID questionId) {
    return questions.handoverTargets(tenant, questionId);
  }

  @PostMapping("/{questionId}/ownership-transfers")
  @PreAuthorize(HANDOVER_ACCESS)
  QuestionView transferOwnership(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID questionId,
      @Valid @RequestBody OwnershipTransferRequest request) {
    return questions.transferOwnership(
        new QuestionHandoverCommand(
            tenant, questionId, request.expectedVersion(), request.reason()),
        request.newAuthorAccountId());
  }

  @PostMapping("/{questionId}/handover-archives")
  @PreAuthorize(
      HANDOVER_ACCESS
          + " and @tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_REVIEW')")
  QuestionView archiveForDepartedAuthor(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID questionId,
      @Valid @RequestBody HandoverArchiveRequest request) {
    return questions.archiveForDepartedAuthor(
        new QuestionHandoverCommand(
            tenant, questionId, request.expectedVersion(), request.reason()));
  }

  record OwnershipTransferRequest(
      @NotNull UUID newAuthorAccountId,
      @NotBlank @Size(max = 500) String reason,
      @NotNull @Min(1) Integer expectedVersion) {
    OwnershipTransferRequest {
      if (reason != null) reason = reason.strip();
    }
  }

  record HandoverArchiveRequest(
      @NotBlank @Size(max = 500) String reason, @NotNull @Min(1) Integer expectedVersion) {
    HandoverArchiveRequest {
      if (reason != null) reason = reason.strip();
    }
  }

  record TransitionQuestionRequest(
      @NotNull QuestionLifecycle targetLifecycle, @NotNull @Min(1) Integer expectedVersion) {}

  @JsonIgnoreProperties("lifecycle")
  record SaveQuestionRequest(
      @NotBlank @Size(max = 10000) String content,
      @NotNull QuestionType type,
      @Size(max = 4) List<@Valid AnswerItemRequest> answerItems,
      @Size(max = 4) String shortAnswer,
      @Min(4) @Max(4) Integer shortAnswerMaxLength,
      @Size(max = 10000) String gradingGuide,
      @Pattern(regexp = ".*\\S.*") @Size(max = 120) String subject,
      @Min(10) @Max(7200) int expectedTimeSeconds,
      @NotNull CognitiveLevel cognitiveLevel,
      QuestionVisibility visibility,
      @Size(max = 500) String source,
      @Size(max = 500) String sourceDocument,
      @Size(max = 200) String sourceVersion,
      @Size(max = 500) String sourceExam,
      @Size(max = 200) String importBatch,
      @Min(1) Integer sourcePage,
      @Min(1) Integer expectedVersion,
      @Size(max = 12) List<@NotBlank @Size(max = 120) String> concepts,
      @Size(max = 12) List<@NotNull UUID> conceptIds,
      UUID primaryConceptId) {
    @JsonAnySetter
    public void rejectUnknownField(String name, Object value) {
      throw new IllegalArgumentException("Trường dữ liệu không được hỗ trợ.");
    }

    SaveQuestionCommand command(TenantContext tenant, UUID questionId) {
      return new SaveQuestionCommand(
          tenant,
          questionId,
          content,
          type,
          answerItems == null
              ? List.of()
              : answerItems.stream().map(AnswerItemRequest::toDomain).toList(),
          shortAnswer,
          shortAnswerMaxLength,
          gradingGuide,
          subject,
          expectedTimeSeconds,
          cognitiveLevel,
          visibility,
          source,
          sourceDocument,
          sourceVersion,
          sourceExam,
          importBatch,
          sourcePage,
          expectedVersion,
          concepts == null ? List.of() : concepts,
          conceptIds,
          primaryConceptId);
    }
  }

  record AnswerItemRequest(
      @NotBlank @Size(min = 1, max = 1) String itemKey,
      @NotBlank @Size(max = 10000) String content,
      boolean correct) {
    AnswerItem toDomain() {
      return new AnswerItem(itemKey, content, correct);
    }
  }
}
