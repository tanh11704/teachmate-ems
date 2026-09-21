package com.ems.teachmate.identity.application.query;

import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.Workspace;
import java.util.UUID;

public record AccountView(UUID id, String email, Workspace workspace) {
  public static AccountView from(Account account) {
    return new AccountView(account.id(), account.email(), account.workspace());
  }
}
