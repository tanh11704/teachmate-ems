package com.ems.teachmate.marketplace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.marketplace.application.port.out.LicenseVerifier;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionVisibility;
import com.ems.teachmate.support.QuestionPackApiFixtures;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class QuestionPackCatalogApiTests extends QuestionPackApiFixtures {
  @MockitoSpyBean LicenseVerifier licenses;

  @Test
  void browsesPublishedVersionsAndKeepsUnlicensedAnswersPrivate() throws Exception {
    Session author = session("SYSTEM_ADMIN", null);
    Session reviewer = session("SYSTEM_ADMIN", null);
    Session teacher = session("STUDENT", null);
    String coverage = "curriculum-" + UUID.randomUUID();
    UUID cover = cover(author);
    UUID one = create(author, reviewer, cover, coverage, 1, true);
    UUID twenty = create(author, reviewer, cover, coverage, 20, true);
    UUID draft = create(author, reviewer, cover, coverage, 1, false);

    JsonNode small = ok(teacher(teacher, PATH + "/" + one));
    assertThat(small.path("previewAvailable").asBoolean()).isFalse();
    assertThat(small.path("samples").isEmpty()).isTrue();
    assertThat(small.path("pack").path("gradeLevel").isNull()).isTrue();
    assertThat(
            ok(teacher(teacher, PATH + "?grade=UNCLASSIFIED&coverage=" + coverage))
                .path("items")
                .toString())
        .contains(one.toString(), twenty.toString());

    String detailPath = PATH + "/" + twenty;
    HttpResponse<String> preview = teacher(teacher, detailPath);
    JsonNode large = ok(preview);
    assertThat(preview.headers().firstValue("Cache-Control")).contains("no-store");
    assertThat(large.path("samples").size()).isEqualTo(3);
    assertThat(large).isEqualTo(ok(teacher(teacher, detailPath)));
    assertThat(large.toString())
        .doesNotContain(
            "gradingGuide",
            "Chấm theo bước",
            "questionId",
            "questionVersion",
            "correct",
            "coverMediaId",
            "storage.test");
    String fullContent = PATH + "/licensed/" + twenty + "/content";
    HttpResponse<String> denied = teacher(teacher, fullContent);
    problem(denied, 403, "LICENSE_REQUIRED");
    assertThat(denied.body()).doesNotContain("Tính đạo hàm", "Chấm theo bước");
    verify(licenses).hasActiveLicense(teacher.account(), teacher.personalWorkspace(), twenty, 1);
    doReturn(true)
        .when(licenses)
        .hasActiveLicense(teacher.account(), teacher.personalWorkspace(), twenty, 1);
    JsonNode licensed = ok(teacher(teacher, fullContent));
    assertThat(licensed.path("questions").size()).isEqualTo(20);
    assertThat(licensed.path("questions").get(0).path("gradingGuide").asString())
        .isEqualTo("Chấm theo bước");
    assertThat(licensed.toString()).doesNotContain("storage.test", "coverMediaId");
    String platformQuestion =
        jdbc.queryForObject(
            """
        SELECT snapshot #>> '{items,0,questionId}' FROM questionbank.question_pack_versions
        WHERE workspace_id=? AND pack_id=? AND pack_version=1
        """,
            String.class,
            PLATFORM,
            twenty);
    problem(teacher(teacher, "/api/v1/questions/" + platformQuestion), 404, "QUESTION_NOT_FOUND");
    assertThat(teacher(teacher, "/api/v1/media/" + cover + "/content").statusCode()).isEqualTo(403);
    assertThat(send("GET", detailPath, null, teacher.personalWorkspace(), null, null).statusCode())
        .isEqualTo(401);
    assertThat(send("GET", detailPath, teacher.token(), PLATFORM, null, null).statusCode())
        .isEqualTo(403);
    assertThat(
            send("GET", detailPath, teacher.token(), reviewer.personalWorkspace(), null, null)
                .statusCode())
        .isEqualTo(403);
    assertThat(
            send(
                    "GET",
                    PATH + "/reviews/cover-images/" + cover + "/content",
                    teacher.token(),
                    PLATFORM,
                    null,
                    null)
                .statusCode())
        .isEqualTo(403);

    String listing = PATH + "/listings/" + twenty;
    String grade = listing + "/grade";
    problem(
        send("PUT", grade, teacher.token(), PLATFORM, "{\"gradeLevel\":10}", null),
        403,
        "ACCESS_DENIED");
    problem(
        send("PUT", grade, reviewer.token(), PLATFORM, "{\"gradeLevel\":13}", null),
        400,
        "PACK_GRADE_INVALID");
    for (int attempt = 0; attempt < 2; attempt++) {
      JsonNode updated =
          ok(send("PUT", grade, reviewer.token(), PLATFORM, "{\"gradeLevel\":10}", null));
      assertThat(updated.path("listing").path("gradeLevel").asInt()).isEqualTo(10);
    }
    assertThat(
            jdbc.queryForObject(
                """
        SELECT count(*) FROM marketplace.question_pack_listing_audit
        WHERE workspace_id=? AND pack_id=? AND action='GRADE_CHANGED'
          AND actor_id=? AND previous_grade_level IS NULL AND new_grade_level=10
        """,
                Integer.class,
                PLATFORM,
                twenty,
                reviewer.account()))
        .isOne();
    String filters = "?subject=To&grade=10&coverage=" + coverage + "&minPrice=99000&maxPrice=99000";
    JsonNode filtered = ok(teacher(teacher, PATH + filters)).path("items");
    assertThat(filtered.size()).isOne();
    assertThat(filtered.get(0).path("packId").asString()).isEqualTo(twenty.toString());
    assertThat(
            ok(teacher(teacher, PATH + "?grade=UNCLASSIFIED&coverage=" + coverage))
                .path("items")
                .toString())
        .contains(one.toString())
        .doesNotContain(twenty.toString());
    assertThat(
            ok(teacher(
                    teacher,
                    PATH + filters.replace("minPrice=99000&maxPrice=99000", "minPrice=99001")))
                .path("items")
                .isEmpty())
        .isTrue();
    problem(teacher(teacher, PATH + "?grade=13"), 400, "PACK_GRADE_INVALID");
    ok(
        send(
            "POST",
            listing + "/unlisting",
            reviewer.token(),
            PLATFORM,
            "{\"reason\":\"Kiểm tra gỡ gói\"}",
            null));

    JsonNode missing = notFound(teacher(teacher, PATH + "/" + UUID.randomUUID()));
    assertThat(notFound(teacher(teacher, detailPath))).isEqualTo(missing);
    assertThat(notFound(teacher(teacher, PATH + "/" + draft))).isEqualTo(missing);
    assertThat(notFound(teacher(teacher, fullContent))).isEqualTo(missing);
    assertThat(ok(teacher(teacher, PATH + filters)).path("items").isEmpty()).isTrue();

    jdbc.update(
        "UPDATE identity.memberships SET status='SUSPENDED' WHERE account_id=? AND workspace_id=?",
        teacher.account(),
        teacher.personalWorkspace());
    assertThat(teacher(teacher, PATH).statusCode()).isEqualTo(403);
  }

  private UUID create(
      Session author, Session reviewer, UUID cover, String coverage, int count, boolean publish)
      throws Exception {
    List<Map<String, Object>> items = new ArrayList<>();
    List<Map<String, Object>> verified = new ArrayList<>();
    for (int index = 0; index < count; index++) {
      UUID id =
          question(
              PLATFORM,
              author.account(),
              QuestionVisibility.PLATFORM,
              QuestionLifecycle.APPROVED,
              "Tài liệu");
      items.add(
          Map.of(
              "questionId",
              id,
              "version",
              1,
              "rightsBasis",
              "PLATFORM_AUTHORED",
              "evidenceReference",
              "FIXTURE"));
      verified.add(Map.of("questionId", id, "version", 1));
    }
    String body =
        json.writeValueAsString(
            Map.of(
                "title",
                "Ôn tập đạo hàm",
                "subject",
                "Toán",
                "coverage",
                coverage,
                "terms",
                "Dùng trong lớp",
                "coverMediaId",
                cover,
                "items",
                items));
    HttpResponse<String> created = send("POST", PATH, author.token(), PLATFORM, body, key());
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    UUID pack = UUID.fromString(data(created).path("id").asString());
    if (publish) {
      ok(
          send(
              "POST",
              PATH + "/authoring/drafts/" + pack + "/review-submissions?expectedDraftRevision=1",
              author.token(),
              PLATFORM,
              null,
              null));
      String input =
          json.writeValueAsString(
              Map.of(
                  "reviewedDraftRevision",
                  1,
                  "verifiedItems",
                  verified,
                  "amount",
                  99000,
                  "currency",
                  "VND",
                  "licenseTerms",
                  "Dùng trong lớp https://storage.test/private"));
      HttpResponse<String> response =
          send("POST", PATH + "/" + pack + "/publish", reviewer.token(), PLATFORM, input, key());
      assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    }
    return pack;
  }

  private HttpResponse<String> teacher(Session teacher, String path) throws Exception {
    return send("GET", path, teacher.token(), teacher.personalWorkspace(), null, null);
  }

  private JsonNode notFound(HttpResponse<String> response) {
    problem(response, 404, "CATALOG_PACK_NOT_FOUND");
    ObjectNode body = json.readTree(response.body()).asObject();
    body.remove("correlationId");
    return body;
  }

  private JsonNode ok(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return data(response);
  }

  private static String key() {
    return UUID.randomUUID().toString();
  }
}
