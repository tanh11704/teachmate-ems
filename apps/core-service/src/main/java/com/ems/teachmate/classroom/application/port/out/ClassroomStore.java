package com.ems.teachmate.classroom.application.port.out;

import com.ems.teachmate.classroom.domain.model.Classroom;
import java.util.List;
import java.util.UUID;

public interface ClassroomStore {
  Classroom create(Classroom classroom);

  List<Classroom> findByWorkspaceId(UUID workspaceId);

  boolean joinCodeExists(String joinCode);
}
