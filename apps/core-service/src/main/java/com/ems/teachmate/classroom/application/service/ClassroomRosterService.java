package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.application.port.in.ClassroomRosterUseCase;
import com.ems.teachmate.classroom.application.port.in.ClassroomUseCase;
import com.ems.teachmate.classroom.application.port.out.EnrollmentStore;
import com.ems.teachmate.classroom.application.query.EnrollmentView;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ClassroomRosterService implements ClassroomRosterUseCase {
  private final EnrollmentStore enrollments;
  private final ClassroomUseCase classrooms;
  private final AccountStore accounts;

  @Override
  @Transactional(readOnly = true)
  public List<EnrollmentView> roster(TenantContext tenant, UUID classroomId) {
    classrooms.get(tenant, classroomId);
    return enrollments.roster(tenant.tenantId(), classroomId).stream()
        .map(
            item ->
                new EnrollmentView(
                    item.id(),
                    item.classroomId(),
                    item.studentId(),
                    accounts
                        .findById(item.studentId())
                        .map(account -> account.email())
                        .orElse("Học sinh"),
                    item.status(),
                    item.joinedAt()))
        .toList();
  }
}
