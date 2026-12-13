package com.ems.teachmate.analytics.application.port.in;

import com.ems.teachmate.analytics.domain.model.EvidenceQuality;
import com.ems.teachmate.analytics.domain.model.EvidenceSource;
import com.ems.teachmate.analytics.domain.model.Maturity;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface StudentTwinQuery {
  StudentTwinView get(TenantContext tenant, UUID classroomId, UUID enrollmentId);

  record StudentTwinView(
      Student student,
      UUID classroomId,
      UUID enrollmentId,
      Policy policy,
      Instant asOf,
      List<Concept> concepts) {}

  record Student(UUID accountId, String displayName) {}

  record Policy(String version, boolean configured) {}

  record Concept(
      UUID conceptId,
      String name,
      String subjectName,
      Maturity maturity,
      BigDecimal masteryEstimate,
      int attemptCount,
      int validItemCount,
      Instant lastObservedAt,
      List<EvidenceSource> sources,
      List<StatePoint> history,
      List<Evidence> evidence) {}

  record StatePoint(Instant asOf, Maturity maturity, String policyVersion, int attemptCount) {}

  record Evidence(
      UUID attemptId,
      UUID assignmentId,
      EvidenceSource sourceType,
      String assignmentKind,
      Instant observedAt,
      int itemCount,
      int answeredCount,
      int unansweredCount,
      int pendingReviewCount,
      BigDecimal earnedScore,
      BigDecimal maxScore,
      EvidenceQuality quality,
      String policyVersion) {}
}
