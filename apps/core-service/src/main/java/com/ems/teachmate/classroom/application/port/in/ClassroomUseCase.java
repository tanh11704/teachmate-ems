package com.ems.teachmate.classroom.application.port.in;

import com.ems.teachmate.classroom.application.command.CreateClassroomCommand;
import com.ems.teachmate.classroom.application.query.ClassroomView;
import java.util.List;
import java.util.UUID;

public interface ClassroomUseCase {
  ClassroomView create(CreateClassroomCommand command);

  List<ClassroomView> findByWorkspace(UUID accountId, UUID workspaceId);
}
