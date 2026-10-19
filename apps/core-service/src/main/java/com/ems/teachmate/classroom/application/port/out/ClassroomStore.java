package com.ems.teachmate.classroom.application.port.out;

import com.ems.teachmate.classroom.application.query.ClassroomJoinSummary;
import com.ems.teachmate.classroom.domain.model.Classroom;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface ClassroomStore {
  Classroom create(TenantContext tenant, Classroom classroom);

  Classroom save(TenantContext tenant, Classroom classroom);

  List<Classroom> findAll(TenantContext tenant);

  Optional<Classroom> findById(TenantContext tenant, UUID classroomId);

  Map<UUID, ClassroomJoinSummary> joinSummaries(TenantContext tenant, List<UUID> classroomIds);

  boolean joinCodeExists(TenantContext tenant, String joinCode);
}
