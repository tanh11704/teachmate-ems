package com.ems.teachmate.identity.application.port.out;

import com.ems.teachmate.identity.domain.model.WorkspaceProfile;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

public interface WorkspaceStore {
  WorkspaceProfile create(WorkspaceProfile workspace);

  Map<UUID, WorkspaceProfile> findByIds(Collection<UUID> ids);
}
