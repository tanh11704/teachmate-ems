package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.application.port.in.PublishAssessment;
import com.ems.teachmate.assessment.application.port.out.*;
import com.ems.teachmate.assessment.application.query.*;
import com.ems.teachmate.assessment.domain.exception.*;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@RequiredArgsConstructor
public class AssessmentPublicationService implements PublishAssessment {
  private final AssessmentReader reader;
  private final AssessmentWriter writer;
  private final AssessmentItemStore items;
  private final AssessmentBlueprintStore blueprints;
  private final BlueprintGenerationStore generations;
  private final QuestionCatalog catalog;
  private final AssessmentPublicationStore publications;
  private final QuestionPublisher questions;
  private final AttemptActivity attempts;
  private final AssessmentAuthorization authorization;
  private final AssessmentPublishedEvents events;
  private final Clock clock;

  @Override
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public PublicationReadinessView readiness(TenantContext tenant, UUID id) {
    authorization.requireConfigurationRead(tenant);
    return evaluate(
        tenant, reader.find(tenant, id).orElseThrow(AssessmentPublicationService::notFound));
  }

  private PublicationReadinessView evaluate(TenantContext tenant, Assessment assessment) {
    AssessmentComposition composition =
        items.find(tenant, assessment.id()).orElseThrow(AssessmentPublicationService::notFound);
    AssessmentPublication previous = publications.latest(tenant, assessment.id()).orElse(null);
    AssessmentBlueprint blueprint = blueprints.find(tenant, assessment.id()).orElse(null);
    BlueprintGeneration generation = generations.latest(tenant, assessment.id()).orElse(null);
    List<ItemRef> refs =
        composition.items().stream()
            .map(i -> new ItemRef(i.questionId(), i.questionVersion()))
            .toList();
    List<PublicationReadiness.ItemCheck> checks;
    if (!authorization.canReadContent(tenant)) {
      checks =
          refs.stream()
              .map(
                  r ->
                      new PublicationReadiness.ItemCheck(
                          PublicationReadiness.Eligibility.NOT_FOUND))
              .toList();
    } else {
      // Do not swallow an exception from the joined questionbank transaction: it marks
      // rollback-only.
      checks =
          catalog.resolve(tenant, refs, Set.copyOf(refs)).stream()
              .map(
                  q ->
                      new PublicationReadiness.ItemCheck(
                          PublicationReadiness.Eligibility.valueOf(q.eligibility().name())))
              .toList();
    }
    Instant now = clock.instant();
    PublicationReadiness.Readiness result =
        PublicationReadiness.evaluate(
            assessment,
            composition,
            checks,
            blueprint == null || generation == null
                ? null
                : new PublicationReadiness.BlueprintFacts(
                    blueprint.version(),
                    generation.status().equals("INCOMPLETE"),
                    generation.blueprintVersion(),
                    generation.resultItemsVersion()),
            previous,
            attempts.hasAttempts(tenant, assessment.id()),
            now);
    AssessmentPolicy policy = assessment.policySnapshot().policy();
    return new PublicationReadinessView(
        assessment.id(),
        assessment.policySnapshot().version(),
        composition.itemsVersion(),
        composition.itemCount(),
        composition.totalPoints(),
        now,
        policy.availability(now),
        policy.opensAt(),
        policy.closesAt(),
        result.blockers(),
        result.warnings(),
        previous,
        previous == null
            || !previous.matchesRequest(
                assessment.id(),
                assessment.policySnapshot().version(),
                composition.itemsVersion()));
  }

  @Override
  @Transactional
  public Result publish(
      TenantContext tenant, UUID id, UUID publicationId, int policyVersion, int itemsVersion) {
    authorization.requirePublish(tenant);
    Assessment assessment =
        writer.findForUpdate(tenant, id).orElseThrow(AssessmentPublicationService::notFound);
    publications.lockId(publicationId);
    AssessmentPublication replay = publications.find(tenant, publicationId).orElse(null);
    if (replay != null) {
      if (!replay.matchesRequest(id, policyVersion, itemsVersion))
        throw new AssessmentPolicyException(
            AssessmentPolicyError.ASSESSMENT_PUBLICATION_CONFLICT, null);
      return new Result(replay, false);
    }
    if (publications.existsElsewhere(publicationId, tenant.tenantId())) throw notFound();
    if (assessment.policySnapshot().version() != policyVersion)
      throw new AssessmentPolicyException(
          AssessmentPolicyError.POLICY_VERSION_CONFLICT, "expectedPolicyVersion");
    AssessmentComposition composition =
        items.find(tenant, id).orElseThrow(AssessmentPublicationService::notFound);
    if (composition.itemsVersion() != itemsVersion)
      throw new AssessmentPolicyException(
          AssessmentPolicyError.ASSESSMENT_ITEMS_VERSION_CONFLICT, "expectedItemsVersion");
    AssessmentPublication identical =
        publications.findByVersions(tenant, id, policyVersion, itemsVersion).orElse(null);
    if (identical != null) return new Result(identical, false);
    PublicationReadinessView readiness = evaluate(tenant, assessment);
    if (!readiness.blockers().isEmpty())
      throw new AssessmentNotPublishableException(readiness.blockers());
    BlueprintGeneration generation = generations.latest(tenant, id).orElse(null);
    AssessmentPublication publication =
        new AssessmentPublication(
            publicationId,
            tenant.tenantId(),
            id,
            readiness.latestPublication() == null
                ? 1
                : readiness.latestPublication().revisionNumber() + 1,
            assessment.policySnapshot(),
            itemsVersion,
            assessment.title(),
            assessment.type(),
            composition.items(),
            generation == null ? null : generation.blueprintVersion(),
            generation == null ? null : generation.id(),
            readiness.warnings(),
            tenant.accountId(),
            clock.instant().truncatedTo(ChronoUnit.MICROS));
    publications.save(tenant, publication);
    for (AssessmentItem item : publication.items())
      questions.pin(tenant, publicationId, item.questionId(), item.questionVersion());
    publications.markPublished(tenant, id);
    events.publish(tenant, publication);
    return new Result(publication, true);
  }

  @Override
  @Transactional(readOnly = true)
  public AssessmentPublication get(TenantContext tenant, UUID id, UUID publicationId) {
    authorization.requireConfigurationRead(tenant);
    return publications
        .find(tenant, publicationId)
        .filter(p -> p.assessmentId().equals(id))
        .orElseThrow(AssessmentPublicationService::notFound);
  }

  private static AssessmentPolicyException notFound() {
    return new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_NOT_FOUND, null);
  }
}
