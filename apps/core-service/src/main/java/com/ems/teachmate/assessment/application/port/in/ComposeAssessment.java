package com.ems.teachmate.assessment.application.port.in;

import com.ems.teachmate.assessment.application.query.CompositionView;
import com.ems.teachmate.assessment.domain.model.AssessmentItem;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;

public interface ComposeAssessment {
  CompositionView get(TenantContext tenant, UUID assessmentId);

  Result replace(
      TenantContext tenant,
      UUID assessmentId,
      int expectedItemsVersion,
      List<AssessmentItem> items);

  record Result(CompositionView view, boolean changed) {}
}
