package com.ems.teachmate.subscription.domain.model;

import com.ems.teachmate.subscription.domain.exception.InvalidEffectiveDateException;
import com.ems.teachmate.subscription.domain.exception.InvalidPlanTermsException;
import com.ems.teachmate.subscription.domain.exception.PlanVersionConflictException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class Plan {
  private final UUID id;
  private final PlanCode code;
  private final String name;
  private final PlanAudience audience;
  private final List<PlanVersion> versions;

  private Plan(
      UUID id, PlanCode code, String name, PlanAudience audience, List<PlanVersion> versions) {
    if (id == null
        || code == null
        || audience == null
        || versions == null
        || versions.isEmpty()
        || versions.stream().anyMatch(Objects::isNull)) {
      throw new InvalidPlanTermsException(
          "Thông tin gói và lịch sử phiên bản không được để trống.");
    }
    if (name == null || name.isBlank() || name.trim().length() > 120) {
      throw new InvalidPlanTermsException("Tên gói phải có từ 1 đến 120 ký tự.");
    }
    this.id = id;
    this.code = code;
    this.name = name.trim();
    this.audience = audience;
    this.versions = new ArrayList<>(versions);
    this.versions.sort(Comparator.comparingInt(PlanVersion::version));
    for (int index = 0; index < this.versions.size(); index++) {
      PlanVersion current = this.versions.get(index);
      if (current.version() != index + 1
          || (index > 0
              && !current.effectiveFrom().isAfter(this.versions.get(index - 1).effectiveFrom()))) {
        throw new InvalidPlanTermsException(
            "Lịch sử phiên bản gói phải liên tiếp và tăng ngày hiệu lực.");
      }
    }
  }

  public static Plan create(
      UUID id,
      PlanCode code,
      String name,
      PlanAudience audience,
      PlanTerms firstTerms,
      Instant effectiveFrom,
      String note,
      UUID actor,
      Instant now) {
    Instant effective = requireEffectiveDate(effectiveFrom, now, null);
    PlanVersion first =
        new PlanVersion(UUID.randomUUID(), 1, effective, firstTerms, note, actor, now);
    return new Plan(id, code, name, audience, List.of(first));
  }

  public static Plan restore(
      UUID id, PlanCode code, String name, PlanAudience audience, List<PlanVersion> versions) {
    return new Plan(id, code, name, audience, versions);
  }

  public PlanVersion scheduleVersion(
      UUID versionId,
      int expectedLatestVersion,
      PlanTerms terms,
      Instant effectiveFrom,
      String note,
      UUID actor,
      Instant now) {
    PlanVersion latest = latestVersion();
    if (expectedLatestVersion != latest.version()) {
      throw new PlanVersionConflictException(null);
    }
    Instant effective = requireEffectiveDate(effectiveFrom, now, latest.effectiveFrom());
    if (latest.version() == Integer.MAX_VALUE) {
      throw new InvalidPlanTermsException("Số phiên bản gói đã đạt giới hạn.");
    }
    PlanVersion next =
        new PlanVersion(versionId, latest.version() + 1, effective, terms, note, actor, now);
    versions.add(next);
    return next;
  }

  private static Instant requireEffectiveDate(
      Instant effectiveFrom, Instant now, Instant previous) {
    if (now == null) {
      throw new InvalidEffectiveDateException();
    }
    Instant effective = effectiveFrom == null ? now : effectiveFrom;
    if (effective.isBefore(now) || (previous != null && !effective.isAfter(previous))) {
      throw new InvalidEffectiveDateException();
    }
    return effective;
  }

  public Optional<PlanVersion> effectiveVersionAt(Instant at) {
    return versions.stream()
        .filter(version -> version.isEffectiveAt(at))
        .max(Comparator.comparing(PlanVersion::effectiveFrom));
  }

  public PlanVersion latestVersion() {
    return versions.get(versions.size() - 1);
  }

  public UUID id() {
    return id;
  }

  public PlanCode code() {
    return code;
  }

  public String name() {
    return name;
  }

  public PlanAudience audience() {
    return audience;
  }

  public List<PlanVersion> versions() {
    return List.copyOf(versions);
  }
}
