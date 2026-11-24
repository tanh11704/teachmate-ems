package com.ems.teachmate.assessment.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.assessment.application.query.BlueprintGeneration;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.*;
import java.time.Instant;
import java.util.*;
import org.mapstruct.*;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface AssessmentBlueprintMapper {
  BlueprintCell cell(AssessmentBlueprintCellEntity entity);

  @Mapping(target = "conceptId", source = "cell.conceptId")
  @Mapping(target = "level", source = "cell.level")
  @Mapping(target = "questionCount", source = "cell.questionCount")
  AssessmentBlueprintCellEntity cellEntity(
      BlueprintCell cell, UUID workspaceId, UUID assessmentId, int blueprintVersion, int position);

  BlueprintGeneration.Cell coverage(BlueprintGenerationCellEntity entity);

  BlueprintGeneration.Item item(BlueprintGenerationItemEntity entity);

  BlueprintGenerationCellEntity coverageEntity(BlueprintGeneration.Cell cell, UUID generationId);

  BlueprintGenerationItemEntity itemEntity(BlueprintGeneration.Item item, UUID generationId);

  BlueprintGenerationEntity generationEntity(BlueprintGeneration generation);

  BlueprintGeneration generation(
      BlueprintGenerationEntity entity,
      List<BlueprintGeneration.Cell> cells,
      List<BlueprintGeneration.Item> items);

  @Mapping(target = "assessmentId", expression = "java(blueprint.assessmentId())")
  @Mapping(target = "workspaceId", expression = "java(blueprint.workspaceId())")
  @Mapping(target = "version", expression = "java(blueprint.version())")
  @Mapping(target = "pointsPerItem", expression = "java(blueprint.pointsPerItem())")
  @Mapping(target = "totalQuestionCount", expression = "java(blueprint.totalQuestionCount())")
  AssessmentBlueprintEntity blueprintEntity(
      AssessmentBlueprint blueprint, UUID createdBy, Instant createdAt);
}
