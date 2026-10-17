package com.ems.teachmate.curriculum.application.port.out;

import com.ems.teachmate.curriculum.domain.model.Curriculum;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Optional;
import java.util.UUID;

/** Writes require an authorized application caller and an existing transaction. */
public interface CurriculumStore {
  Curriculum insertPlatform(Curriculum curriculum);

  Curriculum insertTeacher(TenantContext tenant, Curriculum curriculum);

  Optional<Curriculum> findPlatformById(UUID id);

  Optional<Curriculum> findTeacherById(TenantContext tenant, UUID id);
}
