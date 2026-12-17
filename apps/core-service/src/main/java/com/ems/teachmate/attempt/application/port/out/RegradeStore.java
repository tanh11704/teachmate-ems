package com.ems.teachmate.attempt.application.port.out;

import com.ems.teachmate.attempt.domain.model.Regrade;
import com.ems.teachmate.attempt.domain.model.Regrade.Change;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RegradeStore {
  Optional<Regrade> find(UUID workspaceId, UUID assignmentId, UUID questionId, int toVersion);

  boolean insert(UUID workspaceId, Regrade regrade);

  void insertChange(UUID workspaceId, Change change);

  List<Regrade> forAssignment(UUID workspaceId, UUID assignmentId);

  List<Change> changesForAssignment(UUID workspaceId, UUID assignmentId);
}
