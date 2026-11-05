package com.ems.teachmate.curriculum.domain.model;

import java.util.UUID;

public final class PlatformWorkspace {
  public static final UUID ID = UUID.fromString("00000000-0000-4000-8000-000000000001");
  public static final UUID SYSTEM_ACCOUNT_ID =
      UUID.fromString("00000000-0000-4000-8000-000000000002");

  private PlatformWorkspace() {}
}
