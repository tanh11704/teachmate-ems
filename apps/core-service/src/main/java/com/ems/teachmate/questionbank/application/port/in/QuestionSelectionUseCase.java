package com.ems.teachmate.questionbank.application.port.in;

import com.ems.teachmate.questionbank.application.query.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;

public interface QuestionSelectionUseCase {
  List<SelectableQuestion> resolve(
      TenantContext tenant, List<QuestionVersionRef> refs, Set<QuestionVersionRef> requireCurrent);
}
