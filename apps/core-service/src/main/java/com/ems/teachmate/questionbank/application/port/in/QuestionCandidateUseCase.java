package com.ems.teachmate.questionbank.application.port.in;

import com.ems.teachmate.questionbank.application.query.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;

public interface QuestionCandidateUseCase {
  List<CandidatePool> candidates(TenantContext tenant, List<CandidateCriteria> criteria);
}
