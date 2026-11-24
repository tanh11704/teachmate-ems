package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.application.port.in.EnrollmentActivityQuery;
import com.ems.teachmate.classroom.application.port.out.EnrollmentStore;
import com.ems.teachmate.classroom.application.query.EnrollmentStint;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class EnrollmentActivityService implements EnrollmentActivityQuery {
  private final EnrollmentStore enrollments;

  public EnrollmentActivityService(EnrollmentStore enrollments) {
    this.enrollments = enrollments;
  }

  @Override
  public List<UUID> workspacesWithEnrollmentBetween(Instant from, Instant to) {
    return enrollments.workspacesWithEnrollmentBetween(from, to);
  }

  @Override
  public List<EnrollmentStint> stintsBetween(UUID workspaceId, Instant from, Instant to) {
    return enrollments.stintsBetween(workspaceId, from, to);
  }
}
