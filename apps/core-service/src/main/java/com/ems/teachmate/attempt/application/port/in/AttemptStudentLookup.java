package com.ems.teachmate.attempt.application.port.in;

import java.util.Optional;
import java.util.UUID;

/** Internal lookup for processing events within their source workspace. */
public interface AttemptStudentLookup {
  Optional<UUID> findStudent(UUID workspaceId, UUID attemptId);
}
