package com.ems.teachmate.assessment.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.*;
import java.util.*;
import org.mapstruct.*;

@Mapper(componentModel = "spring")
public interface AssessmentPublicationMapper {
  @Mapping(target = "policyVersion", source = "policySnapshot.version")
  @Mapping(target = "blueprintGenerationId", source = "generationId")
  @Mapping(target = "itemCount", expression = "java(publication.itemCount())")
  @Mapping(target = "totalPoints", expression = "java(publication.totalPoints())")
  AssessmentPublicationEntity toEntity(AssessmentPublication publication);

  @Mapping(target = "workspaceId", source = "entity.workspaceId")
  @Mapping(target = "assessmentId", source = "entity.assessmentId")
  @Mapping(target = "generationId", source = "entity.blueprintGenerationId")
  @Mapping(target = "policySnapshot", source = "snapshot")
  @Mapping(target = "items", source = "items")
  AssessmentPublication toDomain(
      AssessmentPublicationEntity entity, PolicySnapshot snapshot, List<AssessmentItem> items);

  AssessmentItem item(AssessmentPublicationItemEntity entity);

  @Mapping(target = "workspaceId", source = "workspaceId")
  @Mapping(target = "publicationId", source = "publicationId")
  @Mapping(target = "position", source = "position")
  AssessmentPublicationItemEntity itemEntity(
      AssessmentItem item, UUID workspaceId, UUID publicationId, int position);
}
