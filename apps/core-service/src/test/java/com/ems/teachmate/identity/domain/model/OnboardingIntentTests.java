package com.ems.teachmate.identity.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class OnboardingIntentTests {
  @Test
  void intentDeterminesRoleContext() {
    assertContext(
        OnboardingIntent.TEACHING, WorkspaceType.PERSONAL, "Không gian cá nhân", "TEACHER");
    assertContext(OnboardingIntent.LEARNING, WorkspaceType.ACCOUNT, "Hồ sơ học sinh", "STUDENT");
    assertContext(OnboardingIntent.PARENTING, WorkspaceType.ACCOUNT, "Hồ sơ phụ huynh", "PARENT");
  }

  private void assertContext(
      OnboardingIntent intent, WorkspaceType type, String name, String role) {
    assertThat(intent.workspaceType()).isEqualTo(type);
    assertThat(intent.workspaceName()).isEqualTo(name);
    assertThat(intent.initialRoleCode()).isEqualTo(role);
  }
}
