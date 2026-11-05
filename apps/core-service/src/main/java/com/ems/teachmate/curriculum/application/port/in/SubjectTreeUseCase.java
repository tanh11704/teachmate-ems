package com.ems.teachmate.curriculum.application.port.in;

import com.ems.teachmate.curriculum.application.query.SubjectTreeView;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface SubjectTreeUseCase {
  SubjectTreeView tree(TenantContext tenant, UUID subjectId);
}
