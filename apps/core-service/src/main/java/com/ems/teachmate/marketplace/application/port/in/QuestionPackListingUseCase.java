package com.ems.teachmate.marketplace.application.port.in;

import com.ems.teachmate.marketplace.domain.model.ListingStatus;
import com.ems.teachmate.marketplace.domain.model.PriceVersion;
import com.ems.teachmate.marketplace.domain.model.QuestionPackListing;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring.Page;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackReview.ReviewSummary;
import com.ems.teachmate.questionbank.domain.model.QuestionPack;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface QuestionPackListingUseCase {
  String PERMISSION = "QUESTION_PACK_REVIEW";

  void requireAccess(TenantContext tenant);

  ReviewQueue reviewQueue(TenantContext tenant, int page, int size);

  ReviewDetail reviewDraft(TenantContext tenant, UUID packId);

  ReviewDetail returnToDraft(
      TenantContext tenant, UUID packId, int expectedDraftRevision, String note);

  PublishResult publish(TenantContext tenant, PublishInput input);

  ListingPage listings(TenantContext tenant, ListingStatus status, int page, int size);

  ListingDetail listing(TenantContext tenant, UUID packId);

  ListingDetail createPriceVersion(
      TenantContext tenant, UUID packId, int expectedPriceVersion, PriceInput input);

  ListingDetail unlist(TenantContext tenant, UUID packId, String reason);

  ListingDetail setGrade(TenantContext tenant, UUID packId, Integer gradeLevel);

  record ItemRef(UUID questionId, int version) {}

  record PriceInput(long amount, String currency, String licenseTerms, String changeNote) {}

  record PublishInput(
      UUID packId,
      int reviewedDraftRevision,
      List<ItemRef> verifiedItems,
      PriceInput price,
      Integer gradeLevel) {}

  record ReviewQueue(Page<ReviewSummary> page, Map<UUID, String> displayNames) {}

  record ReviewDetail(QuestionPack draft, Map<UUID, String> displayNames) {}

  record ListingPage(Page<QuestionPackListing> page, Map<UUID, String> displayNames) {}

  record PublishResult(ListingDetail detail, boolean created) {}

  record ListingDetail(
      QuestionPackListing listing,
      PriceVersion currentPrice,
      List<PriceVersion> priceHistory,
      Map<UUID, String> displayNames) {}
}
