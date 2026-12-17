package com.ems.teachmate.attempt.application.service;

import com.ems.teachmate.attempt.application.port.in.AttemptStudentLookup;
import com.ems.teachmate.attempt.application.port.out.AttemptStore;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class AttemptStudentLookupService implements AttemptStudentLookup {
  private final AttemptStore attempts;

  public Optional<UUID> findStudent(UUID workspaceId, UUID attemptId) {
    return attempts.findStudent(workspaceId, attemptId);
  }
}
