package com.ems.teachmate.assessment.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.*;
import java.util.*;
import org.mapstruct.*;

@Mapper(componentModel = "spring")
public interface AssessmentAssignmentMapper {
  @Mapping(target = "recipientCount", expression = "java(a.recipientCount())")
  AssessmentAssignmentEntity toEntity(AssessmentAssignment a);

  AssessmentAssignment toDomain(
      AssessmentAssignmentEntity entity,
      List<AssessmentAssignment.Recipient> recipients,
      List<UUID> conceptIds);

  AssessmentAssignment.Recipient recipient(AssessmentAssignmentRecipientEntity entity);

  @Mapping(target = "studentId", source = "recipient.studentId")
  @Mapping(target = "enrollmentId", source = "recipient.enrollmentId")
  AssessmentAssignmentRecipientEntity recipientEntity(
      AssessmentAssignment.Recipient recipient,
      UUID workspaceId,
      UUID assignmentId,
      UUID assessmentId,
      int position);

  AssessmentAssignmentConceptEntity conceptEntity(
      UUID workspaceId, UUID assignmentId, UUID conceptId, int position);
}
