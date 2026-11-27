package com.ems.teachmate.curriculum.application.port.in;

import com.ems.teachmate.curriculum.application.command.SaveSubjectCommand;
import com.ems.teachmate.curriculum.application.query.SubjectView;
import com.ems.teachmate.curriculum.domain.model.SubjectStatus;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public interface SubjectUseCase {
  SubjectView create(SaveSubjectCommand command);

  SubjectView update(SaveSubjectCommand command);

  SubjectView archive(TenantContext tenant, UUID subjectId);

  SubjectView restore(TenantContext tenant, UUID subjectId);

  SubjectView get(TenantContext tenant, UUID subjectId);

  List<SubjectView> list(
      TenantContext tenant, String query, String gradeLevel, SubjectStatus status);
}
