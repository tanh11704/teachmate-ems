package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.application.port.in.ClassroomAccess;
import com.ems.teachmate.classroom.application.port.in.ClassroomRosterUseCase;
import com.ems.teachmate.classroom.application.port.out.EnrollmentStore;
import com.ems.teachmate.classroom.application.query.EnrollmentPageView;
import com.ems.teachmate.classroom.application.query.EnrollmentView;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.EnrollmentPage;
import com.ems.teachmate.identity.application.port.in.AccountDirectoryUseCase;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ClassroomRosterService implements ClassroomRosterUseCase {
  private final EnrollmentStore enrollments;
  private final ClassroomAccess classrooms;
  private final AccountDirectoryUseCase accounts;

  @Override
  @Transactional(readOnly = true)
  public EnrollmentPageView roster(TenantContext tenant, UUID classroomId, int page, int size) {
    classrooms.requireReadable(tenant, classroomId);
    EnrollmentPage result = enrollments.roster(tenant.tenantId(), classroomId, page, size);
    Map<UUID, AccountDirectoryUseCase.StudentIdentity> identities =
        accounts.studentsByIds(tenant, result.items().stream().map(Enrollment::studentId).toList());
    List<EnrollmentView> items =
        result.items().stream()
            .map(
                item ->
                    new EnrollmentView(
                        item.id(),
                        item.classroomId(),
                        item.studentId(),
                        identities
                            .getOrDefault(
                                item.studentId(),
                                new AccountDirectoryUseCase.StudentIdentity(null, null))
                            .displayName(),
                        identities
                            .getOrDefault(
                                item.studentId(),
                                new AccountDirectoryUseCase.StudentIdentity(null, null))
                            .email(),
                        item.status().name(),
                        item.joinedAt()))
            .toList();
    return new EnrollmentPageView(
        items,
        result.page(),
        result.size(),
        result.totalItems(),
        result.totalPages(),
        result.hasNext());
  }
}
