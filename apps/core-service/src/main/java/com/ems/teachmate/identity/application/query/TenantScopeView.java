package com.ems.teachmate.identity.application.query;

import com.ems.teachmate.identity.domain.model.*;
import java.util.*;

public record TenantScopeView(
    AdminTenantSummary summary,
    Map<String, Long> memberCountsByRole,
    Map<String, Long> memberCountsByStatus,
    List<Owner> owners,
    PlatformAdminActionView latestAction) {
  public record Owner(String email, String displayName) {}
}
