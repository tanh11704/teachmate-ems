package com.ems.teachmate.marketplace.application.port.out;

import com.ems.teachmate.marketplace.domain.model.ListingStatus;
import com.ems.teachmate.marketplace.domain.model.PriceVersion;
import com.ems.teachmate.marketplace.domain.model.QuestionPackListing;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring.Page;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface QuestionPackListingStore {
  Optional<QuestionPackListing> find(UUID workspaceId, UUID packId, boolean lock);

  Page<QuestionPackListing> list(UUID workspaceId, ListingStatus status, int page, int size);

  void insert(QuestionPackListing listing);

  void update(QuestionPackListing listing);

  void appendPriceVersion(UUID workspaceId, UUID packId, PriceVersion price);

  List<PriceVersion> priceVersions(UUID workspaceId, UUID packId, int throughVersion);

  void audit(QuestionPackListing listing, UUID actor, Instant at, Action action, String reason);

  void auditGrade(QuestionPackListing listing, UUID actor, Instant at, Integer previousGrade);

  enum Action {
    PUBLISHED,
    PRICE_VERSION_CREATED,
    UNLISTED
  }
}
