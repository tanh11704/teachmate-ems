package com.ems.teachmate.assessment.application.port.out;

import java.util.List;
import java.util.UUID;

public interface StudentClassrooms {
  record ClassroomKey(UUID workspaceId, UUID classroomId) {}

  record CurrentClassroom(UUID workspaceId, UUID classroomId, String name, String subject) {
    public ClassroomKey key() {
      return new ClassroomKey(workspaceId, classroomId);
    }
  }

  List<CurrentClassroom> current(UUID studentId);
}
