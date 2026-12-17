package com.ems.teachmate.support;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class ConsentTestPolicy {
  public static final String JURISDICTION = "ZZ-TEST";
  public static final String APPROVAL = "TEST-FIXTURE-ONLY";
  public static final String FLAG = "GUARDIAN_CONSENT_ENFORCEMENT";

  private ConsentTestPolicy() {}

  public static Map<String, Object> draft(int version, Instant since) {
    return Map.of(
        "jurisdiction",
        JURISDICTION,
        "version",
        version,
        "effectiveFrom",
        since.toString(),
        "ageGroups",
        List.of(
            Map.of(
                "code",
                "NEEDS_GUARDIAN",
                "label",
                "Nhóm cần giám hộ",
                "requiresGuardianConsent",
                true)),
        "purposes",
        List.of(
            rule("CORE_ASSESSMENT"),
            rule("LEARNING_ANALYTICS"),
            rule("GUARDIAN_DISCLOSURE"),
            rule("RESEARCH"),
            rule("MODEL_TRAINING"),
            rule("OPTIONAL_TELEMETRY")));
  }

  private static Map<String, Object> rule(String purpose) {
    return Map.of("purpose", purpose, "basis", "CONSENT", "retentionNote", "Chỉ dùng kiểm thử");
  }

  public static Map<String, Object> grant(String policyId, String... purposes) {
    return Map.of(
        "policyId", policyId, "relationshipAssertion", true, "purposes", List.of(purposes));
  }
}
