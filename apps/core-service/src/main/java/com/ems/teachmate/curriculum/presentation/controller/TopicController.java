package com.ems.teachmate.curriculum.presentation.controller;

import com.ems.teachmate.curriculum.application.command.CreateTopicCommand;
import com.ems.teachmate.curriculum.application.command.ReorderTopicsCommand;
import com.ems.teachmate.curriculum.application.command.UpdateTopicCommand;
import com.ems.teachmate.curriculum.application.port.in.TopicUseCase;
import com.ems.teachmate.curriculum.application.query.TopicView;
import com.ems.teachmate.curriculum.presentation.dto.CreateTopicRequest;
import com.ems.teachmate.curriculum.presentation.dto.ReorderTopicsRequest;
import com.ems.teachmate.curriculum.presentation.dto.UpdateTopicRequest;
import com.ems.teachmate.platform.presentation.ApiResponse;
import com.ems.teachmate.platform.presentation.IdempotentCreate;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${teachmate.api.prefix}/curriculum")
@RequiredArgsConstructor
public class TopicController {
  private final IdempotentCreate idempotency;
  private final TopicUseCase topics;

  @PostMapping("/subjects/{subjectId}/topics")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  ApiResponse<?> create(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestHeader("Idempotency-Key") String key,
      @PathVariable UUID subjectId,
      @RequestBody CreateTopicRequest request) {
    return idempotency.execute(
        tenant,
        "curriculum.topic.create" + ":" + subjectId,
        key,
        request,
        "CONTENT_AUTHOR",
        () ->
            topics.create(
                new CreateTopicCommand(tenant, subjectId, request.parentId(), request.name())));
  }

  @PutMapping("/subjects/{subjectId}/topics/order")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  List<TopicView> reorder(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID subjectId,
      @RequestBody ReorderTopicsRequest request) {
    return topics.reorder(
        new ReorderTopicsCommand(tenant, subjectId, request.parentId(), request.topicIds()));
  }

  @PatchMapping("/topics/{topicId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  TopicView update(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID topicId,
      @RequestBody UpdateTopicRequest request) {
    return topics.update(
        new UpdateTopicCommand(tenant, topicId, request.name(), request.parentId()));
  }

  @DeleteMapping("/topics/{topicId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  ResponseEntity<Void> delete(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID topicId) {
    topics.delete(tenant, topicId);
    return ResponseEntity.noContent().build();
  }
}
