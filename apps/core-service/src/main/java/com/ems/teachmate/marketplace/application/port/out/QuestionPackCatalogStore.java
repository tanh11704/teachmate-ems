package com.ems.teachmate.marketplace.application.port.out;

import com.ems.teachmate.marketplace.application.port.in.QuestionPackCatalog.Pack;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface QuestionPackCatalogStore {
  List<Offer> browse(UUID platformId, Query query, int page, int size);

  Optional<Offer> findPublished(UUID platformId, UUID packId);

  record Query(
      String subject,
      Integer gradeLevel,
      boolean unclassified,
      String coverage,
      Long minPrice,
      Long maxPrice) {}

  record Offer(Pack pack, String licenseTerms) {}
}
