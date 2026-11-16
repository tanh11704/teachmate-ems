package com.ems.teachmate.assessment.presentation.controller;

import com.ems.teachmate.assessment.application.query.PublicationReadinessView;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.assessment.presentation.exception.AssessmentPolicyMessages;
import java.util.*;
import org.mapstruct.*;

@Mapper(componentModel = "spring")
public interface AssessmentPublicationResponseMapper {
  @Mapping(target = "policyVersion", source = "policySnapshot.version")
  AssessmentPublicationResponses.Summary summary(AssessmentPublication publication);

  @Mapping(target = "policyVersion", source = "policySnapshot.version")
  @Mapping(target = "policy", source = "policySnapshot.policy")
  @Mapping(target = "itemCount", expression = "java(publication.itemCount())")
  @Mapping(target = "totalPoints", expression = "java(publication.totalPoints())")
  @Mapping(target = "items", expression = "java(items(publication.items()))")
  AssessmentPublicationResponses.Publication publication(AssessmentPublication publication);

  AssessmentPublicationResponses.Readiness readiness(PublicationReadinessView view);

  default AssessmentPublicationResponses.Blocker blocker(PublicationBlocker blocker) {
    return new AssessmentPublicationResponses.Blocker(
        blocker.code(),
        "/" + blocker.field().replace('.', '/'),
        AssessmentPolicyMessages.blocker(blocker.code()));
  }

  default List<AssessmentPublicationResponses.Item> items(List<AssessmentItem> items) {
    List<AssessmentPublicationResponses.Item> result = new ArrayList<>();
    for (int i = 0; i < items.size(); i++) {
      AssessmentItem item = items.get(i);
      result.add(
          new AssessmentPublicationResponses.Item(
              i + 1, item.questionId(), item.questionVersion(), item.points()));
    }
    return List.copyOf(result);
  }
}
