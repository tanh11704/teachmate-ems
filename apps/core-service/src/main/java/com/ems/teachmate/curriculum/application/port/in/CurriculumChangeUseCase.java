package com.ems.teachmate.curriculum.application.port.in;

import com.ems.teachmate.curriculum.application.query.CurriculumChangePage;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface CurriculumChangeUseCase {
  CurriculumChangePage subjectChanges(TenantContext tenant, UUID subjectId, int page, int size);

  CurriculumChangePage conceptChanges(TenantContext tenant, UUID conceptId, int page, int size);
}
