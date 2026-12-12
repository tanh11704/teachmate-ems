package com.ems.teachmate.marketplace;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.marketplace.application.port.in.QuestionPackCatalog.*;
import com.ems.teachmate.marketplace.application.port.out.LicenseVerifier;
import com.ems.teachmate.marketplace.application.port.out.QuestionPackCatalogStore;
import com.ems.teachmate.marketplace.application.port.out.QuestionPackCatalogStore.Offer;
import com.ems.teachmate.marketplace.application.port.out.QuestionPackCatalogStore.Query;
import com.ems.teachmate.marketplace.application.service.QuestionPackCatalogService;
import com.ems.teachmate.marketplace.domain.exception.QuestionPackListingException;
import com.ems.teachmate.questionbank.application.port.in.PublishedQuestionPackContent;
import com.ems.teachmate.questionbank.domain.model.AnswerItem;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.security.access.AccessDeniedException;

class QuestionPackCatalogServiceTests {
  private final AccountLookupUseCase accounts = mock(AccountLookupUseCase.class);
  private final QuestionPackCatalogStore store = mock(QuestionPackCatalogStore.class);
  private final PublishedQuestionPackContent content = mock(PublishedQuestionPackContent.class);
  private final LicenseVerifier licenses = mock(LicenseVerifier.class);
  private final QuestionPackCatalogService catalog =
      new QuestionPackCatalogService(accounts, store, content, licenses);
  private final TenantContext teacher =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test");
  private final UUID platform = UUID.randomUUID();
  private final UUID packId = UUID.randomUUID();

  @BeforeEach
  void allowTeacher() {
    when(accounts.hasActiveRole(teacher.accountId(), teacher.tenantId(), "TEACHER"))
        .thenReturn(true);
    when(accounts.platformWorkspaceId()).thenReturn(Optional.of(platform));
  }

  @ParameterizedTest
  @CsvSource({"1,0", "2,1", "5,1", "6,2", "10,2", "11,3", "20,3"})
  void limitsStableSamplesFromTheListingVersion(int count, int limit) {
    when(store.findPublished(platform, packId)).thenReturn(Optional.of(offer(count)));
    Question question = question();
    if (limit > 0)
      when(content.firstQuestions(platform, packId, 4, limit))
          .thenReturn(java.util.Collections.nCopies(limit, question));

    Detail detail = catalog.detail(teacher, packId);
    assertThat(detail.previewAvailable()).isEqualTo(limit > 0);
    assertThat(detail.samples()).hasSize(limit);
    assertThat(catalog.detail(teacher, packId)).isEqualTo(detail);
    if (limit == 0) verifyNoInteractions(content);
    else {
      verify(content, times(2)).firstQuestions(platform, packId, 4, limit);
      assertThat(detail.samples().getFirst())
          .isEqualTo(
              new Sample(
                  1, QuestionType.MULTIPLE_CHOICE, "Tính đạo hàm", List.of("2x", "x"), true));
      assertThat(detail.toString())
          .doesNotContain("Đáp án bí mật", "Hướng dẫn chấm", "storage.test");
    }
    verifyNoInteractions(licenses);
  }

  @Test
  void deniesBeforeReadingAndOnlyContinuesForAnActiveLicenseInTheCallerScope() {
    when(store.findPublished(platform, packId)).thenReturn(Optional.of(offer(2)));
    assertCode(() -> catalog.fullContent(teacher, packId), "LICENSE_REQUIRED");
    verify(licenses).hasActiveLicense(teacher.accountId(), teacher.tenantId(), packId, 4);
    verifyNoInteractions(content);

    when(licenses.hasActiveLicense(teacher.accountId(), teacher.tenantId(), packId, 4))
        .thenReturn(true);
    Question question = question();
    when(content.firstQuestions(platform, packId, 4, 2)).thenReturn(List.of(question, question));
    FullContent result = catalog.fullContent(teacher, packId);
    assertThat(result.questions()).hasSize(2);
    assertThat(result.questions().getFirst().choices().getFirst().correct()).isTrue();
    assertThat(result.toString()).doesNotContain("storage.test");
  }

  @Test
  void checksCurrentTeacherRoleInTheSelectedWorkspaceBeforeLookingUpAnyListing() {
    TenantContext otherWorkspace =
        new TenantContext(UUID.randomUUID(), teacher.accountId(), "test");
    assertThatThrownBy(() -> catalog.detail(otherWorkspace, packId))
        .isInstanceOf(AccessDeniedException.class);
    verifyNoInteractions(store, content, licenses);
  }

  @Test
  void hidesMissingListingsBeforeVerifyingLicenses() {
    assertCode(() -> catalog.detail(teacher, packId), "CATALOG_PACK_NOT_FOUND");
    assertCode(() -> catalog.fullContent(teacher, packId), "CATALOG_PACK_NOT_FOUND");
    verifyNoInteractions(content, licenses);
  }

  @Test
  void validatesFiltersAndScopesPublishedCatalogLookupToPlatform() {
    assertCode(
        () -> catalog.browse(teacher, new Filters(null, "13", null, null, null), 0, 20),
        "PACK_GRADE_INVALID");
    assertCode(
        () -> catalog.browse(teacher, new Filters(null, null, null, 200L, 100L), 0, 20),
        "PACK_PRICE_RANGE_INVALID");
    verifyNoInteractions(store);
    Query query = new Query("Toán", null, true, "Đạo hàm", 1L, 99000L);
    when(store.browse(platform, query, 0, 1)).thenReturn(List.of(offer(2), offer(3)));
    CatalogPage result =
        catalog.browse(teacher, new Filters(" Toán ", "UNCLASSIFIED", "Đạo hàm", 1L, 99000L), 0, 1);
    assertThat(result.items()).hasSize(1);
    assertThat(result.hasNext()).isTrue();
    verify(store).browse(platform, query, 0, 1);
    verifyNoInteractions(content, licenses);
  }

  private Offer offer(int count) {
    return new Offer(
        new Pack(
            packId,
            4,
            "Gói đạo hàm",
            "Toán",
            null,
            "Đạo hàm",
            count,
            "99000",
            "VND",
            Instant.EPOCH),
        "Dùng trong lớp");
  }

  private static Question question() {
    Question question = mock(Question.class);
    when(question.type()).thenReturn(QuestionType.MULTIPLE_CHOICE);
    when(question.content())
        .thenReturn("Tính đạo hàm ![Đáp án bí mật](https://storage.test/answer.png)");
    when(question.answerItems())
        .thenReturn(
            List.of(
                new AnswerItem("a", "2x", true),
                new AnswerItem("b", "[x](/api/v1/media/question-images/image/content)", false)));
    when(question.shortAnswer()).thenReturn("Đáp án bí mật");
    when(question.gradingGuide()).thenReturn("Hướng dẫn chấm");
    return question;
  }

  private static void assertCode(Runnable action, String code) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            QuestionPackListingException.class, error -> assertThat(error.code()).isEqualTo(code));
  }
}
