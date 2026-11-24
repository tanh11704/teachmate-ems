package com.ems.teachmate.identity.application.query;

import com.ems.teachmate.identity.domain.model.*;
import java.util.*;

public record AccountScopeView(
    AdminAccountSummary summary,
    boolean platformAdmin,
    List<Membership> memberships,
    Map<UUID, Set<String>> effectivePermissionsByWorkspace,
    PlatformAdminActionView latestAction) {
  public record Membership(
      UUID workspaceId,
      String workspaceName,
      WorkspaceType workspaceType,
      WorkspaceStatus workspaceStatus,
      String role,
      MembershipStatus membershipStatus) {}
}
