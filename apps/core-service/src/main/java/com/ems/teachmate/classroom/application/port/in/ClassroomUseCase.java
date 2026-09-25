package com.ems.teachmate.classroom.application.port.in;

import com.ems.teachmate.classroom.application.command.CreateClassroomCommand;
import com.ems.teachmate.classroom.application.command.UpdateClassroomCommand;
import com.ems.teachmate.classroom.application.query.ClassroomView;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public interface ClassroomUseCase {
  ClassroomView create(CreateClassroomCommand command);

  List<ClassroomView> findAll(TenantContext tenant);

  ClassroomView get(TenantContext tenant, UUID classroomId);

  ClassroomView update(UpdateClassroomCommand command);

  ClassroomView archive(TenantContext tenant, UUID classroomId);

  ClassroomView clone(TenantContext tenant, UUID classroomId, String name);
}
