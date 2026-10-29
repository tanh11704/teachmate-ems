package com.ems.teachmate.identity.domain.model;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.identity.domain.exception.InvalidAccessControlChangeException;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AccessControlChangeTests {
  @Test
  void malformedInternalRecordsThrowTheirOwnException() {
    UUID id = UUID.randomUUID();
    AccessControlSnapshot snapshot =
        new AccessControlSnapshot(null, null, null, Set.of(), null, null);
    assertThatThrownBy(
            () ->
                new AccessControlChange(
                    id,
                    null,
                    AccessControlChangeType.ROLE_CREATED,
                    "REVIEWER",
                    null,
                    null,
                    null,
                    snapshot,
                    Instant.now()))
        .isInstanceOf(InvalidAccessControlChangeException.class);
    assertThatThrownBy(
            () ->
                new AccessControlChange(
                    id,
                    id,
                    AccessControlChangeType.ROLE_UPDATED,
                    "REVIEWER",
                    id,
                    null,
                    snapshot,
                    snapshot,
                    Instant.now()))
        .isInstanceOf(InvalidAccessControlChangeException.class);
    assertThatThrownBy(
            () ->
                new AccessControlChange(
                    id,
                    id,
                    AccessControlChangeType.ACCOUNT_OVERRIDES_REPLACED,
                    null,
                    id,
                    null,
                    snapshot,
                    snapshot,
                    Instant.now()))
        .isInstanceOf(InvalidAccessControlChangeException.class);
  }
}
