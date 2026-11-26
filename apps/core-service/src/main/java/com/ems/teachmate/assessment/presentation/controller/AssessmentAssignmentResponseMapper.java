package com.ems.teachmate.assessment.presentation.controller;

import com.ems.teachmate.assessment.domain.model.AssessmentAssignment;
import java.util.*;
import org.mapstruct.*;

@Mapper(componentModel = "spring")
public interface AssessmentAssignmentResponseMapper {
  @Mapping(target = "recipientCount", expression = "java(a.recipientCount())")
  AssessmentAssignmentResponses.Assignment assignment(
      AssessmentAssignment a, List<UUID> lateJoinerEnrollmentIds);
}
