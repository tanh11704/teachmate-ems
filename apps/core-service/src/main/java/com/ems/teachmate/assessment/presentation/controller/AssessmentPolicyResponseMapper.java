package com.ems.teachmate.assessment.presentation.controller;

import com.ems.teachmate.assessment.application.port.in.ConfigureAssessmentPolicy;
import com.ems.teachmate.assessment.application.query.PolicyPreview;
import com.ems.teachmate.assessment.domain.model.Assessment;
import com.ems.teachmate.assessment.domain.model.PolicySnapshot;
import com.ems.teachmate.assessment.presentation.controller.AssessmentPolicyResponses.*;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface AssessmentPolicyResponseMapper {
  AssessmentResponse toResponse(Assessment assessment);

  List<AssessmentResponse> toResponses(List<Assessment> assessments);

  PolicySnapshotResponse toResponse(PolicySnapshot snapshot);

  @Mapping(target = "id", source = "assessment.id")
  @Mapping(target = "workspaceId", source = "assessment.workspaceId")
  @Mapping(target = "title", source = "assessment.title")
  @Mapping(target = "type", source = "assessment.type")
  @Mapping(target = "status", source = "assessment.status")
  @Mapping(target = "ownerId", source = "assessment.ownerId")
  @Mapping(target = "policySnapshot", source = "assessment.policySnapshot")
  ConfiguredAssessmentResponse toResponse(ConfigureAssessmentPolicy.Result result);

  PolicyPreviewResponse toResponse(PolicyPreview preview);
}
