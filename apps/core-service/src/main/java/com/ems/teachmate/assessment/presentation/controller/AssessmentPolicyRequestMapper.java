package com.ems.teachmate.assessment.presentation.controller;

import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy;
import com.ems.teachmate.assessment.presentation.exception.InvalidAssessmentRequestException;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface AssessmentPolicyRequestMapper {
  AssessmentPolicy toPolicy(AssessmentPolicyController.PolicyRequest request);

  default AssessmentPolicy toConfigurationPolicy(AssessmentPolicyController.PolicyRequest request) {
    try {
      return toPolicy(request);
    } catch (AssessmentPolicyException exception) {
      String field = exception.field() == null ? "policy" : "policy." + exception.field();
      throw new InvalidAssessmentRequestException(exception, field);
    }
  }
}
