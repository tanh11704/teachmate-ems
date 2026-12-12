package com.ems.teachmate.consent.domain.model;

import static com.ems.teachmate.consent.domain.exception.ConsentException.validation;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record ProcessingPolicy(
    UUID id,
    String jurisdiction,
    int version,
    Status status,
    Instant effectiveFrom,
    Instant effectiveTo,
    String approvalReference,
    List<AgeGroupRule> ageGroups,
    List<PurposeRule> purposes,
    UUID createdBy,
    UUID publishedBy,
    Instant publishedAt) {

  public enum Status {
    DRAFT,
    PUBLISHED,
    RETIRED
  }

  public enum Basis {
    CONSENT,
    INDEPENDENT_BASIS_APPROVED
  }

  public record AgeGroupRule(String code, String label, boolean requiresGuardianConsent) {
    public AgeGroupRule {
      if (code == null || !code.matches("[A-Z][A-Z0-9_-]{0,63}"))
        throw validation("/ageGroups", "Mã nhóm tuổi không hợp lệ.");
      if (label == null || label.isBlank() || label.length() > 200)
        throw validation("/ageGroups", "Vui lòng cung cấp nhãn nhóm tuổi.");
    }
  }

  public record PurposeRule(
      ProcessingPurpose purpose, Basis basis, Integer consentTtlDays, String retentionNote) {
    public PurposeRule {
      if (purpose == null || basis == null)
        throw validation("/purposes", "Vui lòng cung cấp mục đích và căn cứ.");
      if (purpose.requiresExplicitOptIn() && basis != Basis.CONSENT)
        throw validation("/purposes", "Mục đích bổ sung cần được đồng ý riêng.");
      if (consentTtlDays != null && (consentTtlDays <= 0 || basis != Basis.CONSENT))
        throw validation("/purposes", "Thời hạn đồng ý không hợp lệ.");
      if (retentionNote == null || retentionNote.length() > 2000)
        throw validation("/purposes", "Ghi chú lưu giữ không hợp lệ.");
    }
  }

  public ProcessingPolicy {
    if (jurisdiction == null || !jurisdiction.matches("[A-Z]{2}(-[A-Z0-9]{1,12})?"))
      throw validation("/jurisdiction", "Mã khu vực không hợp lệ.");
    if (version < 1) throw validation("/version", "Phiên bản phải lớn hơn 0.");
    if (effectiveFrom == null)
      throw validation("/effectiveFrom", "Vui lòng cung cấp thời điểm có hiệu lực.");
    if (effectiveTo != null && !effectiveTo.isAfter(effectiveFrom))
      throw validation("/effectiveTo", "Thời điểm kết thúc phải sau thời điểm có hiệu lực.");
    if (ageGroups == null
        || ageGroups.isEmpty()
        || ageGroups.stream().anyMatch(java.util.Objects::isNull)
        || new HashSet<>(ageGroups.stream().map(AgeGroupRule::code).toList()).size()
            != ageGroups.size())
      throw validation("/ageGroups", "Vui lòng khai báo các nhóm tuổi có mã khác nhau.");
    if (purposes == null
        || purposes.isEmpty()
        || purposes.stream().anyMatch(java.util.Objects::isNull)
        || new HashSet<>(purposes.stream().map(PurposeRule::purpose).toList()).size()
            != purposes.size())
      throw validation("/purposes", "Vui lòng khai báo các mục đích khác nhau.");
    ageGroups = List.copyOf(ageGroups);
    purposes = List.copyOf(purposes);
  }

  public boolean effectiveAt(Instant now) {
    return status == Status.PUBLISHED
        && !now.isBefore(effectiveFrom)
        && (effectiveTo == null || now.isBefore(effectiveTo));
  }

  public Optional<PurposeRule> rule(ProcessingPurpose purpose) {
    return purposes.stream().filter(rule -> rule.purpose() == purpose).findFirst();
  }
}
