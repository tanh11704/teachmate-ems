package com.ems.teachmate.assessment.application.port.out;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** TM-61 must replace NoStudentAttempts with counts from persisted student attempts. */
public interface StudentAttempts {
  Map<UUID, Integer> used(UUID studentId, Collection<UUID> assignmentIds);
}
