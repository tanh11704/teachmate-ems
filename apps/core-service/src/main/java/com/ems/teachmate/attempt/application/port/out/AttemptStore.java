package com.ems.teachmate.attempt.application.port.out;

import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptItem;
import com.ems.teachmate.attempt.domain.model.AttemptStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AttemptStore {
  void lockSlot(UUID workspaceId, UUID assignmentId, UUID studentId);

  Optional<Attempt> findInProgress(UUID workspaceId, UUID assignmentId, UUID studentId);

  int countUsed(UUID workspaceId, UUID assignmentId, UUID studentId);

  void markExpired(Attempt attempt);

  void insert(Attempt attempt);

  void insertItems(Attempt attempt, List<AttemptItem> items);

  Optional<UUID> findStudent(UUID workspaceId, UUID attemptId);

  Optional<Attempt> findOwned(UUID studentId, UUID attemptId);

  Optional<Attempt> findSubmitted(UUID workspaceId, UUID assignmentId, UUID attemptId);

  List<Attempt> forAssignment(UUID workspaceId, UUID assignmentId, boolean lock);

  void lockPublication(UUID workspaceId, UUID publicationId, boolean exclusive);

  Optional<Attempt> findSubmitted(UUID workspaceId, UUID attemptId);

  boolean lockInProgress(Attempt attempt);

  Optional<AttemptStatus> lockStatus(Attempt attempt);

  boolean markSubmitted(Attempt attempt);

  List<AttemptItem> items(Attempt attempt);
}
