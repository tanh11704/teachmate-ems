package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AssessmentPublishedEvents {
  private final DomainEventPublisher events;

  public void publish(TenantContext tenant, AssessmentPublication publication) {
    AssessmentPolicy p = publication.policySnapshot().policy();
    Map<String, Object> policy = new LinkedHashMap<>();
    policy.put("durationSeconds", p.durationSeconds());
    policy.put("maxAttempts", p.maxAttempts());
    policy.put("feedbackReleaseMode", p.feedbackReleaseMode().name());
    policy.put("feedbackDetailLevel", p.feedbackDetailLevel().name());
    policy.put("shuffleQuestions", p.shuffleQuestions());
    policy.put("shuffleAnswers", p.shuffleAnswers());
    policy.put("opensAt", p.opensAt().toString());
    policy.put("closesAt", p.closesAt().toString());
    policy.put("reconnectGraceSeconds", p.reconnectGraceSeconds());
    Map<String, Object> repetition = new LinkedHashMap<>();
    repetition.put("mode", p.repetition().mode().name());
    repetition.put("unseenPercent", p.repetition().unseenPercent());
    repetition.put("minReuseIntervalDays", p.repetition().minReuseIntervalDays());
    repetition.put("maxExposuresPerStudent", p.repetition().maxExposuresPerStudent());
    policy.put("repetition", repetition);
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("assessmentId", publication.assessmentId().toString());
    payload.put("target", Map.of());
    payload.put("policy", policy);
    payload.put("version", publication.policySnapshot().version());
    payload.put("publicationId", publication.id().toString());
    payload.put("revisionNumber", publication.revisionNumber());
    payload.put("itemsVersion", publication.itemsVersion());
    payload.put("itemCount", publication.itemCount());
    payload.put("totalPoints", publication.totalPoints().toPlainString());
    payload.put("publishedBy", publication.publishedBy().toString());
    payload.put("publishedAt", publication.publishedAt().toString());
    events.publish(
        new DomainEventEnvelope(
            UUID.randomUUID(),
            "assessment.published",
            1,
            tenant.tenantId(),
            publication.assessmentId(),
            publication.publishedAt(),
            publication.publishedAt(),
            tenant.correlationId(),
            null,
            "core-service",
            payload));
  }
}
