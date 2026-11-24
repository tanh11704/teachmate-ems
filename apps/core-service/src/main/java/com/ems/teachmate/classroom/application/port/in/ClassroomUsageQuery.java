package com.ems.teachmate.classroom.application.port.in;

import java.util.UUID;

public interface ClassroomUsageQuery {
  long countActive(UUID workspaceId);
}
