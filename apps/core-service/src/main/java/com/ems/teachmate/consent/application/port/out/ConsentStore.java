package com.ems.teachmate.consent.application.port.out;

import com.ems.teachmate.consent.domain.model.GuardianConsent;
import com.ems.teachmate.consent.domain.model.ProcessingPurpose;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConsentStore {
  void lockStudent(UUID studentId);

  List<GuardianConsent> forPolicy(UUID studentId, UUID policyId);

  List<GuardianConsent> forStudent(UUID studentId);

  List<GuardianConsent> forGuardian(UUID studentId, UUID guardianId);

  List<GuardianConsent> forBatch(UUID studentId, UUID guardianId, UUID batchId);

  Optional<GuardianConsent> forParty(UUID consentId, UUID accountId);

  boolean hasDispute(UUID studentId, UUID guardianId, ProcessingPurpose purpose);

  void markElapsed(
      UUID studentId, UUID guardianId, UUID policyId, ProcessingPurpose purpose, Instant now);

  boolean insert(GuardianConsent consent);

  void update(GuardianConsent consent);

  void appendEvent(UUID consentId, UUID actorId, Action action, String reason, Instant now);

  enum Action {
    GRANTED,
    WITHDRAWN,
    DISPUTED
  }
}
