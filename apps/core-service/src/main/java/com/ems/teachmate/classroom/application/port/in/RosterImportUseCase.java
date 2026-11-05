package com.ems.teachmate.classroom.application.port.in;

import com.ems.teachmate.classroom.application.command.RosterImportRowInput;
import com.ems.teachmate.classroom.application.query.RosterImportPreview;
import com.ems.teachmate.classroom.application.query.RosterImportReport;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public interface RosterImportUseCase {
  RosterImportPreview preview(
      TenantContext tenant, UUID classroomId, String fileName, String csv, String emailColumn);

  RosterImportReport commit(
      TenantContext tenant, UUID classroomId, List<RosterImportRowInput> rows);
}
