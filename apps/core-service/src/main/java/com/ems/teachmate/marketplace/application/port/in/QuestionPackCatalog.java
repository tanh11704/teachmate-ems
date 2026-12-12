package com.ems.teachmate.marketplace.application.port.in;

import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface QuestionPackCatalog {
  CatalogPage browse(TenantContext tenant, Filters filters, int page, int size);

  Detail detail(TenantContext tenant, UUID packId);

  FullContent fullContent(TenantContext tenant, UUID packId);

  record Filters(String subject, String grade, String coverage, Long minPrice, Long maxPrice) {}

  record CatalogPage(List<Pack> items, boolean hasNext) {}

  record Pack(
      UUID packId,
      int packVersion,
      String title,
      String subject,
      Integer gradeLevel,
      String coverage,
      int questionCount,
      String amount,
      String currency,
      Instant publishedAt) {}

  record Detail(Pack pack, String licenseTerms, boolean previewAvailable, List<Sample> samples) {}

  record Sample(
      int number, QuestionType type, String stem, List<String> choices, boolean hasMedia) {}

  record FullContent(UUID packId, int packVersion, List<FullQuestion> questions) {}

  record FullQuestion(
      int number,
      QuestionType type,
      String stem,
      List<Choice> choices,
      String shortAnswer,
      String gradingGuide,
      boolean hasMedia) {}

  record Choice(String text, boolean correct) {}
}
