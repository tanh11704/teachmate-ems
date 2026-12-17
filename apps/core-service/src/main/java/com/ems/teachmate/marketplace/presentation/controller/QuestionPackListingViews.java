package com.ems.teachmate.marketplace.presentation.controller;

import com.ems.teachmate.marketplace.application.port.in.QuestionPackListingUseCase.ListingDetail;
import com.ems.teachmate.marketplace.application.port.in.QuestionPackListingUseCase.ReviewDetail;
import com.ems.teachmate.marketplace.domain.model.ListingStatus;
import com.ems.teachmate.marketplace.domain.model.PriceVersion;
import com.ems.teachmate.marketplace.domain.model.QuestionPackListing;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackReview.ReviewSummary;
import com.ems.teachmate.questionbank.domain.model.QuestionPack;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class QuestionPackListingViews {
  private QuestionPackListingViews() {}

  record ActorRef(UUID id, String displayName) {
    static ActorRef from(UUID id, Map<UUID, String> names) {
      return id == null
          ? null
          : new ActorRef(id, names.getOrDefault(id, "Tài khoản chưa có tên hiển thị"));
    }
  }

  record ReviewSummaryView(
      UUID id,
      String title,
      String subject,
      int questionCount,
      int draftRevision,
      ActorRef submittedBy,
      Instant submittedAt) {
    static ReviewSummaryView from(ReviewSummary summary, Map<UUID, String> names) {
      return new ReviewSummaryView(
          summary.id(),
          summary.title(),
          summary.subject(),
          summary.questionCount(),
          summary.draftRevision(),
          ActorRef.from(summary.submittedBy(), names),
          summary.submittedAt());
    }
  }

  record ReviewView(
      UUID id,
      String title,
      String subject,
      String coverage,
      UUID coverMediaId,
      String terms,
      QuestionPack.Status status,
      int draftRevision,
      ActorRef createdBy,
      ActorRef updatedBy,
      Instant createdAt,
      Instant updatedAt,
      ActorRef submittedBy,
      Instant submittedAt,
      List<ReviewItemView> items) {
    static ReviewView from(ReviewDetail detail) {
      QuestionPack pack = detail.draft();
      Map<UUID, String> names = detail.displayNames();
      return new ReviewView(
          pack.id(),
          pack.title(),
          pack.subject(),
          pack.coverage(),
          pack.coverMediaId(),
          pack.terms(),
          pack.status(),
          pack.draftRevision(),
          ActorRef.from(pack.createdBy(), names),
          ActorRef.from(pack.updatedBy(), names),
          pack.createdAt(),
          pack.updatedAt(),
          ActorRef.from(pack.submittedBy(), names),
          pack.submittedAt(),
          pack.items().stream().map(item -> ReviewItemView.from(item, names)).toList());
    }
  }

  record ReviewItemView(
      UUID questionId,
      int version,
      String excerpt,
      QuestionPack.Provenance provenance,
      DeclarationView declaration) {
    static ReviewItemView from(QuestionPack.Item item, Map<UUID, String> names) {
      QuestionPack.Declaration declaration = item.declaration();
      return new ReviewItemView(
          item.questionId(),
          item.version(),
          item.excerpt(),
          item.provenance(),
          new DeclarationView(
              declaration.rightsBasis(),
              declaration.evidenceReference(),
              ActorRef.from(declaration.declaredBy(), names),
              declaration.declaredAt(),
              declaration.status()));
    }
  }

  record DeclarationView(
      QuestionPack.RightsBasis rightsBasis,
      String evidenceReference,
      ActorRef declaredBy,
      Instant declaredAt,
      QuestionPack.DeclarationStatus status) {}

  record ListingView(
      UUID packId,
      int packVersion,
      String title,
      String subject,
      int questionCount,
      UUID coverMediaId,
      ListingStatus status,
      int currentPriceVersion,
      ActorRef publishedBy,
      Instant publishedAt,
      ActorRef unlistedBy,
      Instant unlistedAt,
      String unlistReason,
      Instant updatedAt,
      Integer gradeLevel) {
    static ListingView from(QuestionPackListing listing, Map<UUID, String> names) {
      return new ListingView(
          listing.packId(),
          listing.packVersion(),
          listing.title(),
          listing.subject(),
          listing.questionCount(),
          listing.coverMediaId(),
          listing.status(),
          listing.currentPriceVersion(),
          ActorRef.from(listing.publishedBy(), names),
          listing.publishedAt(),
          ActorRef.from(listing.unlistedBy(), names),
          listing.unlistedAt(),
          listing.unlistReason(),
          listing.updatedAt(),
          listing.gradeLevel());
    }
  }

  record PriceVersionView(
      UUID id,
      int version,
      long amount,
      PriceVersion.Currency currency,
      PriceVersion.LicenseType licenseType,
      String licenseTerms,
      String changeNote,
      ActorRef createdBy,
      Instant createdAt) {
    static PriceVersionView from(PriceVersion price, Map<UUID, String> names) {
      return new PriceVersionView(
          price.id(),
          price.version(),
          price.amount(),
          price.currency(),
          price.licenseType(),
          price.licenseTerms(),
          price.changeNote(),
          ActorRef.from(price.createdBy(), names),
          price.createdAt());
    }
  }

  record ListingDetailView(
      ListingView listing, PriceVersionView currentPrice, List<PriceVersionView> priceHistory) {
    static ListingDetailView from(ListingDetail detail) {
      Map<UUID, String> names = detail.displayNames();
      return new ListingDetailView(
          ListingView.from(detail.listing(), names),
          PriceVersionView.from(detail.currentPrice(), names),
          detail.priceHistory().stream()
              .map(price -> PriceVersionView.from(price, names))
              .toList());
    }
  }
}
