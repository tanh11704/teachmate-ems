package com.ems.teachmate.assessment.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.AssessmentEntity;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.PolicySnapshotEntity;
import java.util.UUID;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring", imports = UUID.class)
public interface PolicySnapshotMapper {
  @Mapping(target = "id", source = "entity.id")
  @Mapping(target = "workspaceId", source = "entity.workspaceId")
  @Mapping(target = "title", source = "entity.title")
  @Mapping(target = "policySnapshot", source = "snapshot")
  Assessment toAssessment(AssessmentEntity entity, PolicySnapshot snapshot);

  @Mapping(target = "policy.durationSeconds", source = "durationSeconds")
  @Mapping(target = "policy.maxAttempts", source = "maxAttempts")
  @Mapping(target = "policy.feedbackReleaseMode", source = "feedbackReleaseMode")
  @Mapping(target = "policy.feedbackDetailLevel", source = "feedbackDetailLevel")
  @Mapping(target = "policy.shuffleQuestions", source = "shuffleQuestions")
  @Mapping(target = "policy.shuffleAnswers", source = "shuffleAnswers")
  @Mapping(target = "policy.opensAt", source = "opensAt")
  @Mapping(target = "policy.closesAt", source = "closesAt")
  @Mapping(target = "policy.reconnectGraceSeconds", source = "reconnectGraceSeconds")
  @Mapping(target = "policy.repetition.mode", source = "repetitionMode")
  @Mapping(target = "policy.repetition.unseenPercent", source = "repetitionUnseenPercent")
  @Mapping(target = "policy.repetition.minReuseIntervalDays", source = "minReuseIntervalDays")
  @Mapping(target = "policy.repetition.maxExposuresPerStudent", source = "maxExposuresPerStudent")
  PolicySnapshot toDomain(PolicySnapshotEntity entity);

  @Mapping(target = "id", expression = "java(UUID.randomUUID())")
  @Mapping(target = "durationSeconds", source = "policy.durationSeconds")
  @Mapping(target = "maxAttempts", source = "policy.maxAttempts")
  @Mapping(target = "feedbackReleaseMode", source = "policy.feedbackReleaseMode")
  @Mapping(target = "feedbackDetailLevel", source = "policy.feedbackDetailLevel")
  @Mapping(target = "shuffleQuestions", source = "policy.shuffleQuestions")
  @Mapping(target = "shuffleAnswers", source = "policy.shuffleAnswers")
  @Mapping(target = "opensAt", source = "policy.opensAt")
  @Mapping(target = "closesAt", source = "policy.closesAt")
  @Mapping(target = "reconnectGraceSeconds", source = "policy.reconnectGraceSeconds")
  @Mapping(target = "repetitionMode", source = "policy.repetition.mode")
  @Mapping(target = "repetitionUnseenPercent", source = "policy.repetition.unseenPercent")
  @Mapping(target = "minReuseIntervalDays", source = "policy.repetition.minReuseIntervalDays")
  @Mapping(target = "maxExposuresPerStudent", source = "policy.repetition.maxExposuresPerStudent")
  PolicySnapshotEntity toEntity(PolicySnapshot snapshot);
}
