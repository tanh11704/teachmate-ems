package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.application.port.in.ClassroomAccess;
import com.ems.teachmate.classroom.application.port.in.ClassroomRosterUseCase;
import com.ems.teachmate.classroom.application.port.out.EnrollmentStore;
import com.ems.teachmate.classroom.application.query.EnrollmentPageView;
import com.ems.teachmate.classroom.application.query.EnrollmentPeriodView;
import com.ems.teachmate.classroom.application.query.EnrollmentView;
import com.ems.teachmate.classroom.domain.model.ClassroomAccessLevel;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.EnrollmentPage;
import com.ems.teachmate.classroom.domain.model.EnrollmentPeriod;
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
    ClassroomAccessLevel level = classrooms.requireReadable(tenant, classroomId);
    EnrollmentPage result = enrollments.roster(tenant.tenantId(), classroomId, page, size);
    Map<UUID, AccountDirectoryUseCase.StudentIdentity> identities =
        accounts.studentsByIds(tenant, result.items().stream().map(Enrollment::studentId).toList());
    Map<UUID, List<EnrollmentPeriod>> periods =
        enrollments.periods(
            tenant.tenantId(), result.items().stream().map(Enrollment::id).toList());
    boolean maskOnly = level == ClassroomAccessLevel.ASSISTANT;
    List<EnrollmentView> items =
        result.items().stream()
            .map(
                item ->
                    toView(
                        item,
                        identities.getOrDefault(
                            item.studentId(),
                            new AccountDirectoryUseCase.StudentIdentity(null, null, null)),
                        periods.getOrDefault(item.id(), List.of()),
                        maskOnly))
            .toList();
    return new EnrollmentPageView(
        items,
        result.page(),
        result.size(),
        result.totalItems(),
        result.totalPages(),
        result.hasNext());
  }

  private EnrollmentView toView(
      Enrollment item,
      AccountDirectoryUseCase.StudentIdentity identity,
      List<EnrollmentPeriod> periods,
      boolean maskOnly) {
    return new EnrollmentView(
        item.id(),
        item.classroomId(),
        item.studentId(),
        identity.displayName(),
        identity.maskedEmail(),
        maskOnly ? null : identity.email(),
        item.status().name(),
        item.joinedAt(),
        item.statusChangedAt(),
        periods.stream()
            .map(
                period ->
                    new EnrollmentPeriodView(
                        period.startedAt(),
                        period.endedAt(),
                        period.endStatus() == null ? null : period.endStatus().name()))
            .toList());
  }
}
