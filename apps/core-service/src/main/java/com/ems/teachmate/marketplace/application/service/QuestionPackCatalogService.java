package com.ems.teachmate.marketplace.application.service;

import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.marketplace.application.port.in.QuestionPackCatalog;
import com.ems.teachmate.marketplace.application.port.out.LicenseVerifier;
import com.ems.teachmate.marketplace.application.port.out.QuestionPackCatalogStore;
import com.ems.teachmate.marketplace.application.port.out.QuestionPackCatalogStore.Offer;
import com.ems.teachmate.marketplace.application.port.out.QuestionPackCatalogStore.Query;
import com.ems.teachmate.marketplace.domain.exception.QuestionPackListingException;
import com.ems.teachmate.marketplace.domain.exception.QuestionPackListingException.Kind;
import com.ems.teachmate.questionbank.application.port.in.PublishedQuestionPackContent;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class QuestionPackCatalogService implements QuestionPackCatalog {
  private final AccountLookupUseCase accounts;
  private final QuestionPackCatalogStore store;
  private final PublishedQuestionPackContent content;
  private final LicenseVerifier licenses;

  @Override
  public CatalogPage browse(TenantContext tenant, Filters filters, int page, int size) {
    UUID platform = platformForTeacher(tenant);
    List<Offer> offers = store.browse(platform, query(filters), page, size);
    return new CatalogPage(
        offers.stream()
            .limit(size)
            .map(Offer::pack)
            .map(QuestionPackCatalogService::metadata)
            .toList(),
        offers.size() > size);
  }

  @Override
  public Detail detail(TenantContext tenant, UUID packId) {
    UUID platform = platformForTeacher(tenant);
    Offer offer = findPublished(platform, packId);
    Pack pack = offer.pack();
    int limit = sampleLimit(pack.questionCount());
    List<Sample> samples = new ArrayList<>(limit);
    if (limit > 0) {
      for (Question question :
          content.firstQuestions(platform, packId, pack.packVersion(), limit)) {
        List<String> choices =
            question.type() == QuestionType.MULTIPLE_CHOICE
                ? question.answerItems().stream()
                    .map(item -> CatalogText.withoutLinks(item.content()))
                    .toList()
                : List.of();
        samples.add(
            new Sample(
                samples.size() + 1,
                question.type(),
                CatalogText.withoutLinks(question.content()),
                choices,
                hasMedia(question)));
      }
    }
    return new Detail(
        metadata(pack),
        CatalogText.withoutLinks(offer.licenseTerms()),
        !samples.isEmpty(),
        List.copyOf(samples));
  }

  @Override
  public FullContent fullContent(TenantContext tenant, UUID packId) {
    UUID platform = platformForTeacher(tenant);
    Pack pack = findPublished(platform, packId).pack();
    if (!licenses.hasActiveLicense(
        tenant.accountId(), tenant.tenantId(), packId, pack.packVersion()))
      throw new QuestionPackListingException(
          Kind.FORBIDDEN, "LICENSE_REQUIRED", "Bạn cần giấy phép hợp lệ để xem toàn bộ gói.");

    List<FullQuestion> questions = new ArrayList<>();
    for (Question question :
        content.firstQuestions(platform, packId, pack.packVersion(), pack.questionCount())) {
      List<Choice> choices =
          question.answerItems().stream()
              .map(item -> new Choice(CatalogText.withoutLinks(item.content()), item.correct()))
              .toList();
      questions.add(
          new FullQuestion(
              questions.size() + 1,
              question.type(),
              CatalogText.withoutLinks(question.content()),
              choices,
              CatalogText.withoutLinks(question.shortAnswer()),
              CatalogText.withoutLinks(question.gradingGuide()),
              hasMedia(question)));
    }
    return new FullContent(packId, pack.packVersion(), List.copyOf(questions));
  }

  private UUID platformForTeacher(TenantContext tenant) {
    if (!accounts.hasActiveRole(tenant.accountId(), tenant.tenantId(), "TEACHER"))
      throw new AccessDeniedException("Bạn không có quyền xem catalog gói câu hỏi.");
    return accounts.platformWorkspaceId().orElseThrow(QuestionPackCatalogService::notFound);
  }

  private Offer findPublished(UUID platform, UUID packId) {
    return store.findPublished(platform, packId).orElseThrow(QuestionPackCatalogService::notFound);
  }

  private static QuestionPackListingException notFound() {
    return new QuestionPackListingException(
        Kind.NOT_FOUND, "CATALOG_PACK_NOT_FOUND", "Không tìm thấy gói câu hỏi.");
  }

  static int sampleLimit(int count) {
    return Math.min(count - 1, (int) Math.min(3, (count + 4L) / 5));
  }

  private static boolean hasMedia(Question question) {
    return CatalogText.hasMedia(question.content())
        || question.answerItems().stream().anyMatch(item -> CatalogText.hasMedia(item.content()))
        || CatalogText.hasMedia(question.shortAnswer())
        || CatalogText.hasMedia(question.gradingGuide());
  }

  private static Pack metadata(Pack pack) {
    return new Pack(
        pack.packId(),
        pack.packVersion(),
        CatalogText.withoutLinks(pack.title()),
        CatalogText.withoutLinks(pack.subject()),
        pack.gradeLevel(),
        CatalogText.withoutLinks(pack.coverage()),
        pack.questionCount(),
        pack.amount(),
        pack.currency(),
        pack.publishedAt());
  }

  private static Query query(Filters filters) {
    String grade = filters.grade();
    boolean unclassified = "UNCLASSIFIED".equals(grade);
    Integer gradeLevel = null;
    if (grade != null && !unclassified) {
      if (!grade.matches("[1-9]|1[0-2]"))
        throw new QuestionPackListingException(
            Kind.BAD_REQUEST, "PACK_GRADE_INVALID", "Chọn khối từ 1 đến 12 hoặc chưa phân loại.");
      gradeLevel = Integer.valueOf(grade);
    }
    Long min = filters.minPrice();
    Long max = filters.maxPrice();
    if ((min != null && min < 0)
        || (max != null && max < 0)
        || (min != null && max != null && min > max))
      throw new QuestionPackListingException(
          Kind.BAD_REQUEST, "PACK_PRICE_RANGE_INVALID", "Khoảng giá không hợp lệ.");
    return new Query(
        contains(filters.subject(), 120),
        gradeLevel,
        unclassified,
        contains(filters.coverage(), 2000),
        min,
        max);
  }

  private static String contains(String value, int maxLength) {
    if (value == null || value.isBlank()) return null;
    String stripped = value.strip();
    if (stripped.codePointCount(0, stripped.length()) > maxLength)
      throw new QuestionPackListingException(
          Kind.BAD_REQUEST, "PACK_FILTER_INVALID", "Giá trị bộ lọc quá dài.");
    return stripped;
  }
}
