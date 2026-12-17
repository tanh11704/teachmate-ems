package com.ems.teachmate.marketplace;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase.AccountSummary;
import com.ems.teachmate.identity.domain.model.WorkspaceType;
import com.ems.teachmate.marketplace.application.port.in.QuestionPackListingUseCase.*;
import com.ems.teachmate.marketplace.application.port.out.QuestionPackListingStore;
import com.ems.teachmate.marketplace.application.port.out.QuestionPackListingStore.Action;
import com.ems.teachmate.marketplace.application.service.QuestionPackListingService;
import com.ems.teachmate.marketplace.application.service.QuestionPackPublishedEvents;
import com.ems.teachmate.marketplace.domain.exception.QuestionPackListingException;
import com.ems.teachmate.marketplace.domain.exception.QuestionPackListingException.Kind;
import com.ems.teachmate.marketplace.domain.model.ListingStatus;
import com.ems.teachmate.marketplace.domain.model.PriceVersion;
import com.ems.teachmate.marketplace.domain.model.PriceVersion.Currency;
import com.ems.teachmate.marketplace.domain.model.PriceVersion.LicenseType;
import com.ems.teachmate.marketplace.domain.model.QuestionPackListing;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackPublication;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackReview;
import com.ems.teachmate.questionbank.domain.model.QuestionPack;
import com.ems.teachmate.questionbank.domain.model.QuestionPack.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;

class QuestionPackListingServiceTests {
  private static final Instant NOW = Instant.parse("2026-12-11T00:00:00Z");
  private final UUID reviewer = UUID.randomUUID();
  private final UUID author = UUID.randomUUID();
  private final UUID workspace = UUID.randomUUID();
  private final UUID pack = UUID.randomUUID();
  private final UUID cover = UUID.randomUUID();
  private final UUID question = UUID.randomUUID();
  private final TenantContext tenant = new TenantContext(workspace, reviewer, "tm-154");
  private final PriceInput offer = new PriceInput(99000, "VND", "Dùng trong lớp", null);
  private final ItemRef verified = new ItemRef(question, 3);
  private final QuestionPackListingStore store = mock(QuestionPackListingStore.class);
  private final QuestionPackReview review = mock(QuestionPackReview.class);
  private final QuestionPackPublication publications = mock(QuestionPackPublication.class);
  private final AccountLookupUseCase accounts = mock(AccountLookupUseCase.class);
  private final DomainEventPublisher events = mock(DomainEventPublisher.class);
  private final QuestionPackListingService service =
      new QuestionPackListingService(
          store,
          review,
          publications,
          new QuestionPackPublishedEvents(events),
          accounts,
          Clock.fixed(NOW, ZoneOffset.UTC));

  @BeforeEach
  void authorize() {
    when(accounts.workspaceType(workspace)).thenReturn(Optional.of(WorkspaceType.PLATFORM));
    when(accounts.activeAccount(reviewer))
        .thenReturn(Optional.of(new AccountSummary(reviewer, "", "Reviewer fixture")));
    when(accounts.hasEffectivePermission(reviewer, workspace, "QUESTION_PACK_REVIEW"))
        .thenReturn(true);
    when(accounts.accountDisplayNames(anyCollection()))
        .thenReturn(Map.of(reviewer, "Reviewer fixture"));
  }

  @Test
  void publishesTheExactReviewedRevisionWithAPriceAuditAndOutboxEvent() {
    QuestionPack draft = draft(author, author);
    when(review.lockPack(workspace, pack)).thenReturn(draft);
    when(publications.freezeReviewedDraft(workspace, pack, 2, reviewer))
        .thenReturn(new Publication(1, NOW, draft.verifiedSnapshot(reviewer, NOW)));
    ArgumentCaptor<PriceVersion> written = ArgumentCaptor.forClass(PriceVersion.class);
    doNothing().when(store).appendPriceVersion(eq(workspace), eq(pack), written.capture());
    when(store.priceVersions(workspace, pack, 1)).thenAnswer(call -> List.of(written.getValue()));

    PublishResult result = service.publish(tenant, publish(List.of(verified)));
    assertThat(result.created()).isTrue();
    ListingDetail created = result.detail();

    assertThat(created.listing()).isEqualTo(published());
    assertThat(created.currentPrice()).isEqualTo(written.getValue());
    assertThat(created.currentPrice().amount()).isEqualTo(99000);
    assertThat(created.currentPrice().licenseType()).isEqualTo(LicenseType.STANDARD);
    verify(store).insert(published());
    verify(store).audit(published(), reviewer, NOW, Action.PUBLISHED, null);
    verify(publications).freezeReviewedDraft(workspace, pack, 2, reviewer);
    ArgumentCaptor<DomainEventEnvelope> event = ArgumentCaptor.forClass(DomainEventEnvelope.class);
    verify(events).publish(event.capture());
    assertThat(event.getValue().eventType()).isEqualTo("question-pack.published");
    assertThat(event.getValue().aggregateId()).isEqualTo(pack);
    assertThat(event.getValue().payload())
        .isEqualTo(
            Map.of(
                "packId",
                pack.toString(),
                "version",
                1,
                "price",
                99000L,
                "currency",
                "VND",
                "licenseType",
                "STANDARD",
                "priceVersion",
                1,
                "publishedAt",
                NOW.toString()));
  }

  @Test
  void replaysPublishedListingAndRejectsANewAttemptAfterUnlisting() {
    QuestionPackListing listing = published();
    when(review.lockPack(workspace, pack)).thenReturn(draft(author, author));
    when(store.find(workspace, pack, true)).thenReturn(Optional.of(listing));
    when(store.priceVersions(workspace, pack, 1)).thenReturn(List.of(price()));
    PublishResult replay = service.publish(tenant, publish(List.of(verified)));
    assertThat(replay.created()).isFalse();
    assertThat(replay.detail().listing()).isEqualTo(listing);
    when(store.find(workspace, pack, true))
        .thenReturn(Optional.of(listing.unlist(reviewer, NOW, "Dừng bán")));
    assertCode(() -> service.publish(tenant, publish(List.of(verified))), "PACK_UNLISTED");
    verifyNoInteractions(publications, events);
    verify(store, never()).insert(any());
  }

  @Test
  void rejectsMissingDuplicateDifferentVersionAndExtraVerification() {
    when(review.lockPack(workspace, pack)).thenReturn(draft(author, author));
    List<List<ItemRef>> invalid =
        List.of(
            List.of(),
            List.of(verified, verified),
            List.of(new ItemRef(question, 2)),
            List.of(verified, new ItemRef(UUID.randomUUID(), 3)));
    for (List<ItemRef> items : invalid) {
      assertThatThrownBy(() -> service.publish(tenant, publish(items)))
          .isInstanceOfSatisfying(
              QuestionPackListingException.class,
              error -> {
                assertThat(error.kind()).isEqualTo(Kind.VALIDATION);
                assertThat(error.errors())
                    .singleElement()
                    .satisfies(
                        item -> {
                          assertThat(item.field()).isEqualTo("/verifiedItems");
                          assertThat(item.code()).isEqualTo("PACK_RIGHTS_UNVERIFIED");
                        });
              });
    }
    verifyNoInteractions(publications, events);
  }

  @Test
  void blocksBothTheSubmitterAndLastEditorFromPublishing() {
    when(review.lockPack(workspace, pack))
        .thenReturn(draft(reviewer, author), draft(author, reviewer));
    for (int attempt = 0; attempt < 2; attempt++) {
      assertThatThrownBy(() -> service.publish(tenant, publish(List.of(verified))))
          .isInstanceOfSatisfying(
              QuestionPackListingException.class,
              error -> {
                assertThat(error.kind()).isEqualTo(Kind.FORBIDDEN);
                assertThat(error.code()).isEqualTo("PACK_SELF_REVIEW_FORBIDDEN");
              });
    }
    verifyNoInteractions(publications, events);
  }

  @Test
  void rejectsStalePriceChangesAndMakesUnlistingFinalWithoutChangingPrices() {
    PriceVersion original = price();
    QuestionPackListing listing = published();
    when(store.find(workspace, pack, true)).thenReturn(Optional.of(listing));
    when(store.priceVersions(workspace, pack, 1)).thenReturn(List.of(original));
    assertCode(
        () -> service.createPriceVersion(tenant, pack, 2, offer), "PACK_PRICE_VERSION_CONFLICT");
    ListingDetail unlisted = service.unlist(tenant, pack, " Dừng bán ");
    assertThat(unlisted.listing().status()).isEqualTo(ListingStatus.UNLISTED);
    assertThat(unlisted.priceHistory()).containsExactly(original);
    verify(store).update(unlisted.listing());
    verify(store).audit(unlisted.listing(), reviewer, NOW, Action.UNLISTED, "Dừng bán");
    when(store.find(workspace, pack, true)).thenReturn(Optional.of(unlisted.listing()));
    assertCode(() -> service.createPriceVersion(tenant, pack, 1, offer), "PACK_UNLISTED");
    assertCode(() -> service.unlist(tenant, pack, "Dừng bán"), "PACK_UNLISTED");
    verify(store, never()).appendPriceVersion(any(), any(), any());
    verifyNoInteractions(events);
  }

  @Test
  void accessRequiresPlatformActiveAccountAndLivePermission() {
    when(accounts.workspaceType(workspace)).thenReturn(Optional.of(WorkspaceType.ORGANIZATION));
    assertThatThrownBy(() -> service.reviewQueue(tenant, 0, 20))
        .isInstanceOf(AccessDeniedException.class);
    when(accounts.workspaceType(workspace)).thenReturn(Optional.of(WorkspaceType.PLATFORM));
    when(accounts.hasEffectivePermission(reviewer, workspace, "QUESTION_PACK_REVIEW"))
        .thenReturn(false);
    assertThatThrownBy(() -> service.listing(tenant, pack))
        .isInstanceOf(AccessDeniedException.class);
    when(accounts.hasEffectivePermission(reviewer, workspace, "QUESTION_PACK_REVIEW"))
        .thenReturn(true);
    when(accounts.activeAccount(reviewer)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.unlist(tenant, pack, "Dừng bán"))
        .isInstanceOf(AccessDeniedException.class);
    verifyNoInteractions(store, review, publications, events);
  }

  private QuestionPack draft(UUID editor, UUID submitter) {
    Declaration declaration =
        new Declaration(
            RightsBasis.PLATFORM_AUTHORED,
            "REF",
            author,
            NOW,
            DeclarationStatus.DECLARED,
            null,
            null);
    Item item =
        new Item(
            question,
            3,
            "Tính đạo hàm",
            new Provenance("Tài liệu", null, null, null, null, null),
            declaration);
    return new QuestionPack(
        pack,
        "Gói đạo hàm",
        "Toán",
        "Khối 12",
        cover,
        "Điều khoản",
        Status.REVIEW,
        2,
        author,
        editor,
        NOW,
        NOW,
        submitter,
        NOW,
        List.of(item));
  }

  private PublishInput publish(List<ItemRef> items) {
    return new PublishInput(pack, 2, items, offer, null);
  }

  private QuestionPackListing published() {
    return new QuestionPackListing(
        workspace,
        pack,
        1,
        "Gói đạo hàm",
        "Toán",
        1,
        cover,
        ListingStatus.PUBLISHED,
        1,
        reviewer,
        NOW,
        null,
        null,
        null,
        NOW,
        "Khối 12",
        null);
  }

  private PriceVersion price() {
    return new PriceVersion(
        UUID.randomUUID(),
        1,
        offer.amount(),
        Currency.VND,
        LicenseType.STANDARD,
        offer.licenseTerms(),
        null,
        reviewer,
        NOW);
  }

  private static void assertCode(Runnable action, String code) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            QuestionPackListingException.class, error -> assertThat(error.code()).isEqualTo(code));
  }
}
