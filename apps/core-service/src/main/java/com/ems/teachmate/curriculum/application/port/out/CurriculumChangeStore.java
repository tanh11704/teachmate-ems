package com.ems.teachmate.curriculum.application.port.out;

import com.ems.teachmate.curriculum.application.query.CurriculumChangePage;
import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public interface CurriculumChangeStore {
  void append(TenantContext tenant, List<CurriculumChange> changes);

  CurriculumChangePage findBySubject(TenantContext tenant, UUID subjectId, int page, int size);

  CurriculumChangePage findByNode(TenantContext tenant, UUID nodeId, int page, int size);
}
