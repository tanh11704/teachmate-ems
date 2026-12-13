package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.application.port.in.PublishAssessment;
import com.ems.teachmate.assessment.application.port.in.ReadItemAnalysis;
import com.ems.teachmate.assessment.application.port.out.BlueprintGenerationStore;
import com.ems.teachmate.assessment.application.port.out.ConceptLabels;
import com.ems.teachmate.assessment.application.port.out.ItemAnalysisQuestions;
import com.ems.teachmate.assessment.application.port.out.ItemResponseSource;
import com.ems.teachmate.assessment.application.query.BlueprintGeneration;
import com.ems.teachmate.assessment.application.query.ConceptLabel;
import com.ems.teachmate.assessment.application.query.ItemAnalysisReport;
import com.ems.teachmate.assessment.application.query.ItemAnalysisReport.BlueprintCoverage;
import com.ems.teachmate.assessment.application.query.ItemAnalysisReport.Cell;
import com.ems.teachmate.assessment.application.query.ItemAnalysisReport.DataSourceStatus;
import com.ems.teachmate.assessment.domain.model.AssessmentItem;
import com.ems.teachmate.assessment.domain.model.AssessmentPublication;
import com.ems.teachmate.assessment.domain.model.FinalizedItemResponse;
import com.ems.teachmate.assessment.domain.model.ItemAnalysisQuestion;
import com.ems.teachmate.assessment.domain.service.ItemAnalysis;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ItemAnalysisService implements ReadItemAnalysis {
  private final AssessmentAuthorization authorization;
  private final PublishAssessment publications;
  private final ItemResponseSource responses;
  private final ItemAnalysisQuestions questions;
  private final BlueprintGenerationStore generations;
  private final ConceptLabels concepts;
  private final int minimumSample;

  ItemAnalysisService(
      AssessmentAuthorization authorization,
      PublishAssessment publications,
      ItemResponseSource responses,
      ItemAnalysisQuestions questions,
      BlueprintGenerationStore generations,
      ConceptLabels concepts,
      @Value("${teachmate.question.statistics.min-sample-size:30}") int minimumSample) {
    this.authorization = authorization;
    this.publications = publications;
    this.responses = responses;
    this.questions = questions;
    this.generations = generations;
    this.concepts = concepts;
    this.minimumSample = minimumSample;
  }

  @Override
  @Transactional(readOnly = true)
  public ItemAnalysisReport get(TenantContext tenant, UUID assessmentId, UUID publicationId) {
    authorization.requireAnalyticsRead(tenant);
    AssessmentPublication publication = publications.get(tenant, assessmentId, publicationId);
    Optional<List<FinalizedItemResponse>> finalized =
        responses.findFinalized(tenant.tenantId(), assessmentId, publicationId);
    if (finalized.isEmpty()) {
      return new ItemAnalysisReport(
          assessmentId,
          publicationId,
          publication.revisionNumber(),
          publication.title(),
          DataSourceStatus.NOT_CONNECTED,
          null,
          null);
    }

    List<ItemAnalysisQuestion> pinned =
        questions.pinned(
            tenant,
            publicationId,
            publication.items().stream().map(AssessmentItem::questionId).toList());
    return new ItemAnalysisReport(
        assessmentId,
        publicationId,
        publication.revisionNumber(),
        publication.title(),
        DataSourceStatus.CONNECTED,
        ItemAnalysis.calculate(pinned, finalized.get(), minimumSample),
        coverage(tenant, publication));
  }

  private BlueprintCoverage coverage(TenantContext tenant, AssessmentPublication publication) {
    if (publication.generationId() == null) return null;

    Optional<BlueprintGeneration> pinned =
        generations
            .findGeneration(tenant, publication.generationId())
            .filter(
                generation ->
                    generation.assessmentId().equals(publication.assessmentId())
                        && generation.blueprintVersion() == publication.blueprintVersion()
                        && Objects.equals(
                            generation.resultItemsVersion(), publication.itemsVersion()));
    if (pinned.isEmpty()) return null;

    BlueprintGeneration generation = pinned.get();
    Map<UUID, ConceptLabel> labels =
        concepts.visible(
            tenant,
            generation.cells().stream()
                .map(BlueprintGeneration.Cell::conceptId)
                .distinct()
                .toList());
    List<Cell> cells =
        generation.cells().stream()
            .map(
                cell -> {
                  ConceptLabel label = labels.get(cell.conceptId());
                  return new Cell(
                      cell.position(),
                      cell.conceptId(),
                      label == null ? null : label.name(),
                      cell.level(),
                      cell.requested(),
                      cell.selected());
                })
            .toList();
    return new BlueprintCoverage(generation.blueprintVersion(), cells);
  }
}
