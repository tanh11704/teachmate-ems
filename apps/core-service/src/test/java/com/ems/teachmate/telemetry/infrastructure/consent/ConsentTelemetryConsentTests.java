package com.ems.teachmate.telemetry.infrastructure.consent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.ems.teachmate.consent.application.port.in.ProcessingEligibilityUseCase;
import com.ems.teachmate.consent.domain.model.ProcessingPurpose;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ConsentTelemetryConsentTests {
  private final ProcessingEligibilityUseCase eligibility = mock(ProcessingEligibilityUseCase.class);
  private final ConsentTelemetryConsent consent = new ConsentTelemetryConsent(eligibility);

  @Test
  void checksLearningAnalyticsForTheVerifiedOwnerWhenEnforced() {
    UUID student = UUID.randomUUID();
    when(eligibility.isEnforcementActive()).thenReturn(true);
    assertThat(consent.allowed(student)).isFalse();
    verify(eligibility).eligibleForProcessing(student, ProcessingPurpose.LEARNING_ANALYTICS);
    verifyNoMoreInteractionsAfterEnforcementCheck();
    when(eligibility.eligibleForProcessing(student, ProcessingPurpose.LEARNING_ANALYTICS))
        .thenReturn(true);
    assertThat(consent.allowed(student)).isTrue();
  }

  @Test
  void allowsLegacyIngestWhenEnforcementIsOff() {
    assertThat(consent.allowed(UUID.randomUUID())).isTrue();
    verifyNoMoreInteractionsAfterEnforcementCheck();
  }

  private void verifyNoMoreInteractionsAfterEnforcementCheck() {
    verify(eligibility).isEnforcementActive();
    verifyNoMoreInteractions(eligibility);
  }
}
