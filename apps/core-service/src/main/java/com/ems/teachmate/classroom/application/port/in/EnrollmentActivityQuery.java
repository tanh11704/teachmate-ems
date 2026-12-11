package com.ems.teachmate.classroom.application.port.in;

import com.ems.teachmate.classroom.application.query.EnrollmentStint;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface EnrollmentActivityQuery {
  List<UUID> workspacesWithEnrollmentBetween(Instant from, Instant to);

  List<EnrollmentStint> stintsBetween(UUID workspaceId, Instant from, Instant to);
}
