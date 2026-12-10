package com.ems.teachmate.assessment.application.port.out;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Returns counts and resumability for the student's eligible assignments at the catalog time. */
public interface StudentAttempts {
  Map<UUID, Summary> summaries(UUID studentId, Collection<UUID> assignmentIds, Instant now);

  record Summary(int used, boolean resumable) {}
}
