package com.ems.teachmate.marketplace.domain.model;

import com.ems.teachmate.marketplace.domain.exception.QuestionPackListingException;
import com.ems.teachmate.marketplace.domain.exception.QuestionPackListingException.Kind;
import java.time.Instant;
import java.util.UUID;

public record QuestionPackListing(
    UUID workspaceId,
    UUID packId,
    int packVersion,
    String title,
    String subject,
    int questionCount,
    UUID coverMediaId,
    ListingStatus status,
    int currentPriceVersion,
    UUID publishedBy,
    Instant publishedAt,
    UUID unlistedBy,
    Instant unlistedAt,
    String unlistReason,
    Instant updatedAt,
    String coverage,
    Integer gradeLevel) {
  public static void validateGrade(Integer gradeLevel) {
    if (gradeLevel != null && (gradeLevel < 1 || gradeLevel > 12))
      throw new QuestionPackListingException(
          Kind.BAD_REQUEST, "PACK_GRADE_INVALID", "Khối lớp phải nằm trong khoảng từ 1 đến 12.");
  }

  public QuestionPackListing withGrade(Integer grade, Instant at) {
    requirePublished();
    return new QuestionPackListing(
        workspaceId,
        packId,
        packVersion,
        title,
        subject,
        questionCount,
        coverMediaId,
        status,
        currentPriceVersion,
        publishedBy,
        publishedAt,
        unlistedBy,
        unlistedAt,
        unlistReason,
        at,
        coverage,
        grade);
  }

  public void requirePublished() {
    if (status == ListingStatus.UNLISTED)
      throw new QuestionPackListingException(
          Kind.CONFLICT, "PACK_UNLISTED", "Gói đã bị gỡ nên không thể phát hành lại hoặc đổi giá.");
  }

  public QuestionPackListing unlist(UUID actor, Instant at, String reason) {
    requirePublished();
    return new QuestionPackListing(
        workspaceId,
        packId,
        packVersion,
        title,
        subject,
        questionCount,
        coverMediaId,
        ListingStatus.UNLISTED,
        currentPriceVersion,
        publishedBy,
        publishedAt,
        actor,
        at,
        reason,
        at,
        coverage,
        gradeLevel);
  }

  public QuestionPackListing withPriceVersion(int version, Instant at) {
    requirePublished();
    return new QuestionPackListing(
        workspaceId,
        packId,
        packVersion,
        title,
        subject,
        questionCount,
        coverMediaId,
        status,
        version,
        publishedBy,
        publishedAt,
        null,
        null,
        null,
        at,
        coverage,
        gradeLevel);
  }
}
