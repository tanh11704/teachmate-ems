package com.ems.teachmate.identity.domain.model;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.identity.domain.exception.InvalidPlatformAdminRequestException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlatformAdminActionTests {
  @Test
  void validatesTargetsAndReason() {
    UUID id = UUID.randomUUID();
    for (PlatformAdminActionType type : PlatformAdminActionType.values()) {
      boolean account = type.name().startsWith("ACCOUNT");
      assertThat(
              new PlatformAdminAction(
                  id,
                  id,
                  type,
                  account ? id : null,
                  account ? null : id,
                  "ACTIVE",
                  "SUSPENDED",
                  "Lý do",
                  null,
                  Instant.now()))
          .isNotNull();
      assertThatThrownBy(
              () ->
                  new PlatformAdminAction(
                      id, id, type, id, id, "ACTIVE", "SUSPENDED", "Lý do", null, Instant.now()))
          .isInstanceOf(InvalidPlatformAdminRequestException.class);
      assertThatThrownBy(
              () ->
                  new PlatformAdminAction(
                      id,
                      id,
                      type,
                      null,
                      null,
                      "ACTIVE",
                      "SUSPENDED",
                      "Lý do",
                      null,
                      Instant.now()))
          .isInstanceOf(InvalidPlatformAdminRequestException.class);
      assertThatThrownBy(
              () ->
                  new PlatformAdminAction(
                      id,
                      id,
                      type,
                      account ? null : id,
                      account ? id : null,
                      "ACTIVE",
                      "SUSPENDED",
                      "Lý do",
                      null,
                      Instant.now()))
          .isInstanceOf(InvalidPlatformAdminRequestException.class);
      for (String reason : new String[] {"", "  ", "x".repeat(501)})
        assertThatThrownBy(
                () ->
                    new PlatformAdminAction(
                        id,
                        id,
                        type,
                        account ? id : null,
                        account ? null : id,
                        "ACTIVE",
                        "SUSPENDED",
                        reason,
                        null,
                        Instant.now()))
            .isInstanceOf(InvalidPlatformAdminRequestException.class);
    }
  }
}
