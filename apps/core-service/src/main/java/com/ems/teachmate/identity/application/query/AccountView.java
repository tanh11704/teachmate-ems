package com.ems.teachmate.identity.application.query;

import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.Portal;
import com.ems.teachmate.identity.domain.model.WorkspaceType;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public record AccountView(
    UUID id, String email, String displayName, String avatarUrl, List<MembershipView> memberships) {
  public static AccountView from(Account account, List<MembershipView> memberships) {
    return new AccountView(
        account.id(),
        account.email(),
        account.displayName(),
        imageUrl(account.avatarMediaId()),
        List.copyOf(memberships));
  }

  private static String imageUrl(UUID mediaId) {
    return mediaId == null
        ? "/profile-defaults/account-avatar.svg"
        : "/api/v1/media/" + mediaId + "/content";
  }

  public record MembershipView(
      UUID workspaceId,
      String workspaceName,
      WorkspaceType workspaceType,
      Set<String> roles,
      Set<Portal> portals,
      Set<String> permissions) {}
}
