package com.ems.teachmate.assessment.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.assessment.domain.model.AssessmentItem;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.AssessmentItemEntity;
import java.time.Instant;
import java.util.UUID;
import org.mapstruct.*;

@Mapper(componentModel = "spring")
public interface AssessmentItemMapper {
  AssessmentItem toDomain(AssessmentItemEntity entity);

  @Mapping(target = "questionId", source = "item.questionId")
  @Mapping(target = "questionVersion", source = "item.questionVersion")
  @Mapping(target = "points", source = "item.points")
  AssessmentItemEntity toEntity(
      AssessmentItem item,
      UUID workspaceId,
      UUID assessmentId,
      int position,
      UUID addedBy,
      Instant addedAt);
}
