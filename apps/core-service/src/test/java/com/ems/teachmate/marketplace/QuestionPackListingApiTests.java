package com.ems.teachmate.marketplace;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.media.application.port.out.ObjectStorage;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionVisibility;
import com.ems.teachmate.support.QuestionPackApiFixtures;
import java.io.ByteArrayInputStream;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class QuestionPackListingApiTests extends QuestionPackApiFixtures {
  private static final String AUTHOR = "QUESTION_PACK_AUTHOR";
  private static final String REVIEWER = "QUESTION_PACK_REVIEW";

  @Test
  void reviewsLegacyDraftThenPublishesRepricesAndUnlistsWithImmutableHistory() throws Exception {
    Session author = session("TEACHER", AUTHOR);
    Session reviewer = session("TEACHER", REVIEWER);
    jdbc.update(
        "UPDATE identity.accounts SET display_name='Người duyệt' WHERE id=?", reviewer.account());
    jdbc.update(
        "UPDATE identity.accounts SET display_name='Người biên soạn' WHERE id=?", author.account());
    JsonNode me = data(request("GET", "/api/v1/auth/me", reviewer, null, null));
    assertThat(me.path("memberships").toString())
        .contains(REVIEWER, "ADMIN")
        .doesNotContain(AUTHOR);
    assertThat(
            request(
                    "POST",
                    "/api/v1/auth/authorization-codes",
                    reviewer,
                    """
        {"portal":"ADMIN","redirectUri":"http://localhost:5177/auth/callback"}
        """,
                    null)
                .statusCode())
        .isEqualTo(200);

    Draft draft = createDraft(author);
    UUID pack = draft.id();
    String publish = PATH + "/" + pack + "/publish";
    String review = PATH + "/reviews/" + pack;
    String listing = PATH + "/listings/" + pack;
    String submit =
        PATH + "/authoring/drafts/" + pack + "/review-submissions?expectedDraftRevision=1";
    String input = publishInput(draft.question(), "VND");
    problem(request("GET", review, reviewer, null, null), 404, "PACK_NOT_FOUND");
    problem(request("POST", publish, reviewer, input, key()), 409, "PACK_NOT_IN_REVIEW");

    jdbc.update(
        """
        UPDATE questionbank.question_packs SET draft=(draft - 'submittedBy' - 'submittedAt')
          #- '{items,0,declaration,verifiedBy}' #- '{items,0,declaration,verifiedAt}'
        WHERE workspace_id=? AND id=?
        """,
        PLATFORM,
        pack);
    JsonNode submitted = ok(request("POST", submit, author, null, null), 200);
    assertThat(submitted.path("status").asString()).isEqualTo("REVIEW");
    assertThat(ok(request("POST", submit, author, null, null), 200)).isEqualTo(submitted);
    assertThat(
            ok(request("GET", PATH + "/reviews", reviewer, null, null), 200)
                .path("items")
                .toString())
        .contains(pack.toString());
    JsonNode underReview = ok(request("GET", review, reviewer, null, null), 200);
    assertThat(underReview.path("submittedBy").path("displayName").asString())
        .isEqualTo("Người biên soạn");
    assertThat(underReview.path("items").get(0).path("declaration").path("status").asString())
        .isEqualTo("DECLARED");
    when(objects.get(anyString()))
        .thenAnswer(
            invocation ->
                new ObjectStorage.StoredObject(
                    new ByteArrayInputStream(PNG), "image/png", PNG.length));
    HttpResponse<String> cover =
        request(
            "GET",
            PATH + "/reviews/cover-images/" + draft.cover() + "/content",
            reviewer,
            null,
            null);
    assertThat(cover.statusCode()).isEqualTo(200);
    assertThat(cover.headers().firstValue("Cache-Control")).contains("no-store");

    String returnPath = review + "/returns?expectedDraftRevision=1";
    problem(
        request("POST", returnPath, reviewer, "{\"note\":\" \"}", null),
        422,
        "PACK_VALIDATION_ERROR");
    JsonNode returned =
        ok(request("POST", returnPath, reviewer, "{\"note\":\"Bổ sung dẫn chứng\"}", null), 200);
    assertThat(returned.path("status").asString()).isEqualTo("DRAFT");
    assertThat(returned.path("submittedBy").isNull()).isTrue();
    assertThat(returned.path("draftRevision").asInt()).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                """
        SELECT review_note FROM questionbank.question_pack_audit
        WHERE workspace_id=? AND pack_id=? AND action='REVIEW_RETURNED'
        """,
                String.class,
                PLATFORM,
                pack))
        .isEqualTo("Bổ sung dẫn chứng");
    ok(request("POST", submit, author, null, null), 200);

    HttpResponse<String> unverified =
        request(
            "POST",
            publish,
            reviewer,
            json.writeValueAsString(
                Map.of(
                    "reviewedDraftRevision",
                    1,
                    "verifiedItems",
                    List.of(),
                    "amount",
                    99000,
                    "currency",
                    "VND",
                    "licenseTerms",
                    "Dùng trong lớp")),
            key());
    problem(unverified, 422, "PACK_VALIDATION_ERROR");
    assertThat(json.readTree(unverified.body()).path("errors").get(0).path("code").asString())
        .isEqualTo("PACK_RIGHTS_UNVERIFIED");
    problem(
        request("POST", publish, reviewer, input.replace("99000", "99000.50"), key()),
        422,
        "PACK_VALIDATION_ERROR");
    problem(
        request("POST", publish, reviewer, publishInput(draft.question(), "USD"), key()),
        422,
        "PACK_VALIDATION_ERROR");
    assertThat(
            jdbc.queryForObject(
                """
        SELECT count(*) FROM questionbank.question_pack_versions WHERE workspace_id=? AND pack_id=?
        """,
                Integer.class,
                PLATFORM,
                pack))
        .isZero();

    String publishKey = key();
    HttpResponse<String> published = request("POST", publish, reviewer, input, publishKey);
    JsonNode offer = ok(published, 201);
    assertThat(offer.path("listing").path("status").asString()).isEqualTo("PUBLISHED");
    assertThat(offer.path("listing").path("publishedBy").path("displayName").asString())
        .isEqualTo("Người duyệt");
    assertThat(offer.path("currentPrice").path("amount").asLong()).isEqualTo(99000);
    assertThat(offer.path("currentPrice").path("currency").asString()).isEqualTo("VND");
    assertThat(offer.path("currentPrice").path("licenseTerms").asString())
        .isEqualTo("Dùng trong lớp");
    HttpResponse<String> replay = request("POST", publish, reviewer, input, publishKey);
    assertThat(replay.statusCode()).isEqualTo(201);
    assertThat(json.readTree(replay.body())).isEqualTo(json.readTree(published.body()));
    problem(
        request("POST", publish, reviewer, input.replace("99000", "89000"), publishKey),
        409,
        "IDEMPOTENCY_KEY_REUSED");
    problem(
        request("POST", PATH + "/" + UUID.randomUUID() + "/publish", reviewer, input, publishKey),
        409,
        "IDEMPOTENCY_KEY_REUSED");
    assertThat(ok(request("GET", listing, reviewer, null, null), 200)).isEqualTo(offer);
    problem(request("GET", review, reviewer, null, null), 404, "PACK_NOT_FOUND");
    assertThat(
            jdbc.queryForObject(
                """
        SELECT snapshot#>>'{items,0,declaration,verifiedBy}' FROM questionbank.question_pack_versions
        WHERE workspace_id=? AND pack_id=?
        """,
                String.class,
                PLATFORM,
                pack))
        .isEqualTo(reviewer.account().toString());

    String pricePath = listing + "/price-versions?expectedPriceVersion=1";
    String newPrice =
        """
        {"amount":109000,"currency":"VND","licenseTerms":"Dùng nội bộ","changeNote":"Cập nhật giá"}
        """;
    JsonNode repriced = ok(request("POST", pricePath, reviewer, newPrice, null), 201);
    assertThat(repriced.path("currentPrice").path("version").asInt()).isEqualTo(2);
    assertThat(repriced.path("priceHistory").get(1)).isEqualTo(offer.path("currentPrice"));
    problem(
        request("POST", pricePath, reviewer, newPrice, null), 409, "PACK_PRICE_VERSION_CONFLICT");
    assertThat(
            jdbc.queryForObject(
                """
        SELECT amount FROM marketplace.question_pack_price_versions WHERE workspace_id=? AND pack_id=? AND version=1
        """,
                Long.class,
                PLATFORM,
                pack))
        .isEqualTo(99000L);

    String unlistPath = listing + "/unlisting";
    String unlistBody = "{\"reason\":\"Dừng bán\"}";
    JsonNode unlisted = ok(request("POST", unlistPath, reviewer, unlistBody, null), 200);
    assertThat(unlisted.path("listing").path("status").asString()).isEqualTo("UNLISTED");
    assertThat(unlisted.path("listing").path("unlistReason").asString()).isEqualTo("Dừng bán");
    assertThat(unlisted.path("priceHistory")).isEqualTo(repriced.path("priceHistory"));
    assertThat(
            ok(request("GET", PATH + "/listings?status=PUBLISHED", reviewer, null, null), 200)
                .path("items")
                .toString())
        .doesNotContain(pack.toString());
    assertThat(
            ok(request("GET", PATH + "/listings?status=UNLISTED", reviewer, null, null), 200)
                .path("items")
                .toString())
        .contains(pack.toString());
    problem(request("POST", publish, reviewer, input, key()), 409, "PACK_UNLISTED");
    problem(request("POST", pricePath, reviewer, newPrice, null), 409, "PACK_UNLISTED");
    problem(request("POST", unlistPath, reviewer, unlistBody, null), 409, "PACK_UNLISTED");
    assertImmutableRows(pack);

    List<String> outbox =
        jdbc.queryForList(
            """
        SELECT payload FROM platform.domain_event_outbox
        WHERE tenant_id=? AND aggregate_id=? AND event_type='question-pack.published'
        """,
            String.class,
            PLATFORM,
            pack);
    assertThat(outbox)
        .singleElement()
        .satisfies(
            event ->
                assertThat(json.readTree(event).path("payload").path("price").asLong())
                    .isEqualTo(99000));
  }

  @Test
  void concurrentPublishKeysCreateOneListingPriceAndEvent() throws Exception {
    Session author = session("TEACHER", AUTHOR);
    Session reviewer = session("TEACHER", REVIEWER);
    Draft draft = createDraft(author);
    ok(
        request(
            "POST",
            PATH
                + "/authoring/drafts/"
                + draft.id()
                + "/review-submissions?expectedDraftRevision=1",
            author,
            null,
            null),
        200);
    String path = PATH + "/" + draft.id() + "/publish";
    String payload = publishInput(draft.question(), "VND");
    try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
      Future<HttpResponse<String>> left =
          pool.submit(() -> request("POST", path, reviewer, payload, key()));
      Future<HttpResponse<String>> right =
          pool.submit(() -> request("POST", path, reviewer, payload, key()));
      HttpResponse<String> first = left.get(20, TimeUnit.SECONDS);
      HttpResponse<String> second = right.get(20, TimeUnit.SECONDS);
      assertThat(List.of(first.statusCode(), second.statusCode()))
          .containsExactlyInAnyOrder(200, 201);
      assertThat(data(first)).isEqualTo(data(second));
    }
    assertThat(
            jdbc.queryForObject(
                """
        SELECT count(*) FROM marketplace.question_pack_price_versions WHERE workspace_id=? AND pack_id=?
        """,
                Integer.class,
                PLATFORM,
                draft.id()))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                """
        SELECT count(*) FROM platform.domain_event_outbox
        WHERE tenant_id=? AND aggregate_id=? AND event_type='question-pack.published'
        """,
                Integer.class,
                PLATFORM,
                draft.id()))
        .isEqualTo(1);
  }

  @Test
  void rejectsAuthorOnlyWrongWorkspaceSuspendedMembershipAndDenyOverride() throws Exception {
    Session author = session("TEACHER", AUTHOR);
    String reviews = PATH + "/reviews";
    problem(request("GET", reviews, author, null, null), 403, "ACCESS_DENIED");
    problem(
        request(
            "POST",
            PATH + "/" + UUID.randomUUID() + "/publish",
            author,
            publishInput(UUID.randomUUID(), "VND"),
            key()),
        403,
        "ACCESS_DENIED");

    Session reviewer = session("TEACHER", REVIEWER);
    UUID organization = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces (id, name, type) VALUES (?, 'Test org', 'ORGANIZATION')",
        organization);
    jdbc.update(
        """
        INSERT INTO identity.memberships (id, account_id, workspace_id, role, status)
        VALUES (?, ?, ?, 'ORG_MANAGER', 'ACTIVE')
        """,
        UUID.randomUUID(),
        reviewer.account(),
        organization);
    grant(reviewer.account(), organization, REVIEWER, "GRANT");
    Session scoped = login(reviewer);
    problem(send("GET", reviews, scoped.token(), organization, null, null), 403, "ACCESS_DENIED");
    problem(
        request("GET", PATH + "/listings/" + UUID.randomUUID(), reviewer, null, null),
        404,
        "PACK_NOT_FOUND");
    jdbc.update(
        "UPDATE identity.memberships SET status='SUSPENDED' WHERE account_id=? AND workspace_id=?",
        reviewer.account(),
        PLATFORM);
    problem(request("GET", reviews, reviewer, null, null), 403, "ACCESS_DENIED");

    Session admin = session("SYSTEM_ADMIN", null);
    ok(request("GET", reviews, admin, null, null), 200);
    grant(admin.account(), PLATFORM, REVIEWER, "DENY");
    problem(request("GET", reviews, admin, null, null), 403, "ACCESS_DENIED");
  }

  private Draft createDraft(Session author) throws Exception {
    UUID item =
        question(
            PLATFORM,
            author.account(),
            QuestionVisibility.PLATFORM,
            QuestionLifecycle.APPROVED,
            "Tài liệu");
    UUID image = cover(author);
    JsonNode created = ok(request("POST", PATH, author, body(image, item, "REF-01"), key()), 201);
    return new Draft(UUID.fromString(created.path("id").asString()), item, image);
  }

  private String publishInput(UUID item, String currency) {
    return json.writeValueAsString(
        Map.of(
            "reviewedDraftRevision",
            1,
            "verifiedItems",
            List.of(Map.of("questionId", item, "version", 1)),
            "amount",
            99000,
            "currency",
            currency,
            "licenseTerms",
            "Dùng trong lớp"));
  }

  private void assertImmutableRows(UUID pack) {
    assertThat(
            jdbc.queryForList(
                """
        SELECT action FROM marketplace.question_pack_listing_audit
        WHERE workspace_id=? AND pack_id=? ORDER BY occurred_at
        """,
                String.class,
                PLATFORM,
                pack))
        .containsExactly("PUBLISHED", "PRICE_VERSION_CREATED", "UNLISTED");
    for (String sql :
        List.of(
            "UPDATE marketplace.question_pack_price_versions SET amount=1 WHERE workspace_id=? AND pack_id=?",
            "DELETE FROM marketplace.question_pack_price_versions WHERE workspace_id=? AND pack_id=?",
            "UPDATE marketplace.question_pack_listing_audit SET reason='test' WHERE workspace_id=? AND pack_id=?",
            "DELETE FROM marketplace.question_pack_listing_audit WHERE workspace_id=? AND pack_id=?",
            "UPDATE marketplace.question_pack_listings SET status='PUBLISHED' WHERE workspace_id=? AND pack_id=?",
            "DELETE FROM marketplace.question_pack_listings WHERE workspace_id=? AND pack_id=?")) {
      assertThatThrownBy(() -> jdbc.update(sql, PLATFORM, pack))
          .isInstanceOf(DataAccessException.class);
    }
  }

  private HttpResponse<String> request(
      String method, String path, Session user, String body, String key) throws Exception {
    return send(method, path, user.token(), PLATFORM, body, key);
  }

  private JsonNode ok(HttpResponse<String> response, int status) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
    return data(response);
  }

  private static String key() {
    return UUID.randomUUID().toString();
  }

  private record Draft(UUID id, UUID question, UUID cover) {}
}
