package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.curriculum.domain.model.PlatformWorkspace;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
@TestPropertySource(properties = "spring.application.name=taxonomy-prerequisite-release-test")
class TaxonomyPrerequisiteReleaseApiTests extends CurriculumApiTestSupport {
  private static final String CHANGES = API + "/platform/draft/changes";
  private static final String RELEASES = API + "/platform/releases";
  private Account teacher;
  private Account admin;
  private String subject;
  private String prerequisite;
  private String alternative;
  private String dependent;

  @BeforeEach
  void fixture() throws Exception {
    teacher = register("TEACHING");
    Account publisher = register("TEACHING");
    addMembership(publisher.accountId(), PlatformWorkspace.ID, "SYSTEM_ADMIN");
    Account session = login(publisher);
    admin =
        new Account(
            session.accountId(),
            session.email(),
            session.password(),
            session.accessToken(),
            PlatformWorkspace.ID);
    subject = createSubject(admin, "Toán");
    String chapter = createTopic(admin, subject, null, "Ứng dụng đạo hàm");
    String lesson = createTopic(admin, subject, chapter, "Xét cực trị");
    prerequisite = concept(lesson, "Đạo hàm");
    alternative = concept(lesson, "Đạo hàm cấp hai");
    dependent = concept(lesson, "Cực trị");
  }

  @Test
  void previewsBothDirectionsOfChangeAndPublishesEdgeOnlyUpdates() throws Exception {
    add(prerequisite);
    publish(0);
    remove(prerequisite);
    add(alternative);

    assertThat(send("GET", CHANGES, null, teacher, null).statusCode()).isEqualTo(403);
    JsonNode preview = data(send("GET", CHANGES, null, admin, null));
    assertThat(preview.path("baseVersion").asInt()).isEqualTo(1);
    assertThat(preview.path("items").size()).isEqualTo(2);
    JsonNode added = preview.path("items").get(0);
    assertThat(added.path("change").asString()).isEqualTo("PREREQUISITE_ADDED");
    assertThat(added.path("nodeId").asString()).isEqualTo(dependent);
    assertThat(added.path("nameAfter").asString()).isEqualTo("Cực trị");
    assertThat(added.path("relatedNodeId").asString()).isEqualTo(alternative);
    assertThat(added.path("relatedName").asString()).isEqualTo("Đạo hàm cấp hai");
    JsonNode removed = preview.path("items").get(1);
    assertThat(removed.path("change").asString()).isEqualTo("PREREQUISITE_REMOVED");
    assertThat(removed.path("nodeId").asString()).isEqualTo(dependent);
    assertThat(removed.path("nameBefore").asString()).isEqualTo("Cực trị");
    assertThat(removed.path("relatedNodeId").asString()).isEqualTo(prerequisite);
    assertThat(removed.path("relatedName").asString()).isEqualTo("Đạo hàm");

    publish(1);
    assertThat(data(send("GET", CHANGES, null, admin, null)).path("items").isEmpty()).isTrue();
    assertProblem(requestRelease(1), 409, "CURRICULUM_TAXONOMY_RELEASE_STALE");
    assertProblem(requestRelease(2), 409, "CURRICULUM_TAXONOMY_NO_CHANGES");
  }

  @Test
  void readsOnlyLatestPublishedGraphAndRetainsOlderSnapshots() throws Exception {
    UUID beforeEdges = publish(0);
    add(prerequisite);
    assertThat(links(tree(), dependent, "prerequisites").isEmpty()).isTrue();
    UUID firstWithEdge = publish(1);
    JsonNode published = tree();
    assertThat(published.path("version").asInt()).isEqualTo(2);
    assertLink(links(published, dependent, "prerequisites"), prerequisite, "Đạo hàm");
    assertLink(links(published, prerequisite, "dependents"), dependent, "Cực trị");

    assertProblem(
        send("POST", edgePath(), edgeBody(prerequisite), teacher, null),
        404,
        "CURRICULUM_NOT_FOUND");
    Account otherTeacher = register("TEACHING");
    assertThat(data(send("GET", treePath(), null, otherTeacher, null))).isEqualTo(published);
    jdbc.update(
        "UPDATE identity.memberships SET status = 'SUSPENDED' WHERE account_id = ?",
        otherTeacher.accountId());
    assertThat(send("GET", treePath(), null, otherTeacher, null).statusCode()).isEqualTo(403);

    remove(prerequisite);
    add(alternative);
    assertThat(
            send("POST", API + "/concepts/" + alternative + "/archive", null, admin, null)
                .statusCode())
        .isEqualTo(200);
    assertThat(
            send(
                    "PATCH",
                    API + "/concepts/" + prerequisite,
                    "{\"name\":\"Đạo hàm mới\"}",
                    admin,
                    null)
                .statusCode())
        .isEqualTo(200);
    assertThat(tree()).isEqualTo(published);

    UUID newest = publish(2);
    JsonNode latest = tree();
    assertThat(latest.path("version").asInt()).isEqualTo(3);
    assertThat(links(latest, dependent, "prerequisites").isEmpty()).isTrue();
    assertThat(links(latest, prerequisite, "dependents").isEmpty()).isTrue();
    assertThat(latest.toString()).doesNotContain(alternative);

    assertThat(snapshotPrerequisiteIds(beforeEdges)).isEmpty();
    assertThat(snapshotPrerequisiteIds(firstWithEdge))
        .containsExactly(UUID.fromString(prerequisite));
    assertThat(snapshotPrerequisiteIds(newest)).containsExactly(UUID.fromString(alternative));
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "DELETE FROM curriculum.taxonomy_release_prerequisites WHERE release_id = ?",
                    firstWithEdge))
        .isInstanceOf(DataAccessException.class)
        .hasMessageContaining("Published taxonomy is immutable");
  }

  @Test
  void keepsCrossSubjectEdgesInDraftWhenPublishing() throws Exception {
    String otherSubject = createSubject(admin, "Vật lí");
    String chapter = createTopic(admin, otherSubject, null, "Động học");
    String lesson = createTopic(admin, otherSubject, chapter, "Vận tốc");
    String externalPrerequisite = concept(lesson, "Chuyển động");
    add(externalPrerequisite);
    add(prerequisite);

    UUID firstRelease = publish(0);
    assertThat(snapshotPrerequisiteIds(firstRelease))
        .containsExactly(UUID.fromString(prerequisite));
    assertLink(links(tree(), dependent, "prerequisites"), prerequisite, "Đạo hàm");

    assertThat(
            send("POST", API + "/subjects/" + otherSubject + "/archive", null, admin, null)
                .statusCode())
        .isEqualTo(200);
    assertThat(snapshotPrerequisiteIds(publish(1))).containsExactly(UUID.fromString(prerequisite));
  }

  private String concept(String lesson, String name) throws Exception {
    HttpResponse<String> response =
        send(
            "POST",
            API + "/topics/" + lesson + "/concepts",
            "{\"name\":\"" + name + "\"}",
            admin,
            null);
    assertThat(response.statusCode()).isEqualTo(201);
    return data(response).path("id").asString();
  }

  private String edgePath() {
    return API + "/concepts/" + dependent + "/prerequisites";
  }

  private static String edgeBody(String id) {
    return "{\"prerequisiteId\":\"" + id + "\"}";
  }

  private void add(String id) throws Exception {
    assertThat(send("POST", edgePath(), edgeBody(id), admin, null).statusCode()).isEqualTo(204);
  }

  private void remove(String id) throws Exception {
    assertThat(send("DELETE", edgePath() + "/" + id, null, admin, null).statusCode())
        .isEqualTo(204);
  }

  private HttpResponse<String> requestRelease(int expected) throws Exception {
    return send(
        "POST",
        RELEASES,
        "{\"note\":\"Phát hành\",\"expectedVersion\":" + expected + "}",
        admin,
        null);
  }

  private UUID publish(int expected) throws Exception {
    HttpResponse<String> response = requestRelease(expected);
    assertThat(response.statusCode()).isEqualTo(201);
    return UUID.fromString(data(response).path("id").asString());
  }

  private String treePath() {
    return API + "/platform/subjects/" + subject + "/tree";
  }

  private JsonNode tree() throws Exception {
    HttpResponse<String> response = send("GET", treePath(), null, teacher, null);
    assertThat(response.statusCode()).isEqualTo(200);
    return data(response);
  }

  private static JsonNode links(JsonNode tree, String id, String field) {
    for (JsonNode concept : tree.path("chapters").get(0).path("lessons").get(0).path("concepts")) {
      if (id.equals(concept.path("id").asString())) {
        JsonNode links = concept.path(field);
        assertThat(links.isArray()).isTrue();
        return links;
      }
    }
    throw new AssertionError("Missing concept " + id);
  }

  private static void assertLink(JsonNode links, String id, String name) {
    assertThat(links.size()).isEqualTo(1);
    assertThat(links.get(0).path("id").asString()).isEqualTo(id);
    assertThat(links.get(0).path("name").asString()).isEqualTo(name);
  }

  private List<UUID> snapshotPrerequisiteIds(UUID releaseId) {
    return jdbc.queryForList(
        """
        SELECT prerequisite_id FROM curriculum.taxonomy_release_prerequisites
        WHERE release_id = ? AND concept_id = ?
        """,
        UUID.class,
        releaseId,
        UUID.fromString(dependent));
  }
}
