package com.ems.teachmate.guardian.domain;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.guardian.domain.exception.*;
import com.ems.teachmate.guardian.domain.model.*;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GuardianLinkTest {
  private final Instant now = Instant.parse("2026-10-29T00:00:00Z");

  private GuardianInvitation invitation(Instant expiry) {
    return new GuardianInvitation(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "parent@example.test",
        InitiatorType.STUDENT,
        UUID.randomUUID(),
        UUID.randomUUID(),
        null,
        "test-hash",
        "test-code-hash",
        GuardianInvitationStatus.PENDING,
        expiry,
        now,
        null,
        null,
        null);
  }

  @Test
  void expiresAtExactBoundary() {
    assertThat(invitation(now).expiredAt(now)).isTrue();
    assertThat(invitation(now.plusSeconds(1)).expiredAt(now)).isFalse();
    assertThatThrownBy(() -> invitation(now).accept(now, UUID.randomUUID()))
        .isInstanceOf(GuardianInvitationExpiredException.class);
  }

  @Test
  void acceptanceRecordsParentAndTimeAndCannotBeReused() {
    UUID parent = UUID.randomUUID();
    GuardianInvitation accepted = invitation(now.plusSeconds(60)).accept(now, parent);
    assertThat(accepted.status()).isEqualTo(GuardianInvitationStatus.ACCEPTED);
    assertThat(accepted.acceptedAt()).isEqualTo(now);
    assertThat(accepted.acceptedBy()).isEqualTo(parent);
    assertThatThrownBy(() -> accepted.accept(now, parent))
        .isInstanceOf(GuardianInvitationUnavailableException.class);
  }

  @Test
  void revocationIsImmutableAndCannotBeRepeated() {
    UUID parent = UUID.randomUUID();
    GuardianLink original =
        GuardianLink.activate(parent, UUID.randomUUID(), UUID.randomUUID(), now);
    GuardianLink revoked = original.revoke(now.plusSeconds(1), parent, "Lý do mẫu");
    assertThat(original.status()).isEqualTo(GuardianLinkStatus.ACTIVE);
    assertThat(revoked.revokedBy()).isEqualTo(parent);
    assertThat(revoked.revokeReason()).isEqualTo("Lý do mẫu");
    assertThatThrownBy(() -> revoked.revoke(now, parent, null))
        .isInstanceOf(GuardianLinkStateConflictException.class);
  }
}
