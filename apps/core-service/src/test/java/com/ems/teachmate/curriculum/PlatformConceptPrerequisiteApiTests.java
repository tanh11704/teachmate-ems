package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.curriculum.domain.model.PlatformWorkspace;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

@TestPropertySource(properties = "spring.application.name=platform-concept-prerequisite-test")
class PlatformConceptPrerequisiteApiTests extends CurriculumApiTestSupport {
  private static final String RELEASES = API + "/platform/releases";
  private static final String PLATFORM_SUBJECTS = API + "/platform/subjects";
  private static final String LESSON_NAME = "Quy tắc đạo hàm";
  private static final String PUBLISHED_NAME = "Đạo hàm";
  private Account teacher;
  private Account admin;
  private String platformSubject;
  private String platformSubjectName;
  private String platformLesson;
  private String p;
  private String q;
  private String workspaceSubject;
  private String workspaceLesson;
  private String a;
  private String b;

  @BeforeEach
  void createTrees() throws Exception {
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
    platformSubjectName = "Toán chuẩn " + UUID.randomUUID();
    platformSubject = createSubject(admin, platformSubjectName);
    platformLesson = createLesson(admin, platformSubject, LESSON_NAME);
    p = createConcept(admin, platformLesson, PUBLISHED_NAME);
    q = createConcept(admin, platformLesson, "Giới hạn");
    workspaceSubject = createSubject(teacher, "Toán của tôi");
    workspaceLesson = createLesson(teacher, workspaceSubject, "Cực trị");
    a = createConcept(teacher, workspaceLesson, "Ứng dụng đạo hàm");
    b = createConcept(teacher, workspaceLesson, "Bài toán cực trị");
  }

  @Test
  void addsPublishedPrerequisiteAndReadsSnapshotAndHistory() throws Exception {
    publish();
    assertThat(send("PATCH", conceptPath(p), "{\"name\":\"Tên nháp\"}", admin, null).statusCode())
        .isEqualTo(200);

    HttpResponse<String> response = add(teacher, b, p, "PLATFORM");
    assertThat(response.statusCode()).isEqualTo(204);
    assertThat(response.body()).isEmpty();
    assertThat(
            jdbc.queryForObject(
                """
                SELECT count(*) FROM curriculum.concept_platform_prerequisites
                WHERE workspace_id = ? AND subject_id = ? AND concept_id = ?
                  AND platform_concept_id = ? AND created_by = ?
                """,
                Integer.class,
                teacher.workspaceId(),
                UUID.fromString(workspaceSubject),
                UUID.fromString(b),
                UUID.fromString(p),
                teacher.accountId()))
        .isEqualTo(1);
    assertThat(add(teacher, b, a, null).statusCode()).isEqualTo(204);
    JsonNode direct = get(prerequisitesPath(b), teacher);
    JsonNode links = direct.path("prerequisites");
    assertThat(links.size()).isEqualTo(2);
    assertPlatformLink(links.get(0), "ACTIVE", "ACTIVE");
    assertThat(links.get(1).path("id").asString()).isEqualTo(a);
    assertThat(links.get(1).path("source").asString()).isEqualTo("WORKSPACE");
    assertThat(direct.path("dependents").isEmpty()).isTrue();
    assertHistory("PREREQUISITE_ADDED");
  }

  @Test
  void discoversPublishedCandidatesAndReloadsTheChosenPlatformPrerequisite() throws Exception {
    assertThat(ids(get(PLATFORM_SUBJECTS, teacher))).doesNotContain(platformSubject);
    assertProblem(
        send("GET", platformTreePath(platformSubject), null, teacher, null),
        404,
        "CURRICULUM_NOT_FOUND");

    assertThat(send("POST", conceptPath(q) + "/archive", null, admin, null).statusCode())
        .isEqualTo(200);
    publish();
    String draft = createConcept(admin, platformLesson, "Chưa phát hành");
    JsonNode subject = itemWithId(get(PLATFORM_SUBJECTS, teacher), platformSubject);
    assertThat(subject.path("name").asString()).isEqualTo(platformSubjectName);
    JsonNode tree = get(platformTreePath(subject.path("id").asString()), teacher);
    JsonNode lesson = itemWithId(tree.path("chapters").get(0).path("lessons"), platformLesson);
    assertThat(lesson.path("name").asString()).isEqualTo(LESSON_NAME);
    JsonNode candidates = lesson.path("concepts");
    assertThat(ids(candidates)).containsExactly(p).doesNotContain(q, draft);
    String candidateId = candidates.get(0).path("id").asString();

    assertThat(get(prerequisitesPath(b), teacher).path("prerequisites").isEmpty()).isTrue();
    assertThat(add(teacher, b, candidateId, "PLATFORM").statusCode()).isEqualTo(204);
    JsonNode links = get(prerequisitesPath(b), teacher).path("prerequisites");
    assertThat(ids(links)).containsExactly(candidateId);
    assertPlatformLink(links.get(0), "ACTIVE", "ACTIVE");
  }

  @Test
  void resolvesPlatformLinkInPublishedTreeAndAllowsRemovalAfterArchiving() throws Exception {
    publish();
    assertThat(add(teacher, b, p, "PLATFORM").statusCode()).isEqualTo(204);
    JsonNode link = itemWithId(get(prerequisitesPath(b), teacher).path("prerequisites"), p);
    assertPlatformLink(link, "ACTIVE", "ACTIVE");

    String treePath = platformTreePath(link.path("subjectId").asString());
    JsonNode chapter = get(treePath, teacher).path("chapters").get(0);
    JsonNode lesson = itemWithId(chapter.path("lessons"), link.path("lessonId").asString());
    JsonNode concept = itemWithId(lesson.path("concepts"), link.path("id").asString());
    assertThat(concept.path("name").asString()).isEqualTo(link.path("name").asString());
    assertThat(concept.path("dependents").isEmpty()).isTrue();
    assertProblem(
        send(
            "PATCH",
            conceptPath(link.path("id").asString()),
            "{\"name\":\"Tên sửa\"}",
            teacher,
            null),
        404,
        "CURRICULUM_NOT_FOUND");

    assertThat(send("POST", conceptPath(p) + "/archive", null, admin, null).statusCode())
        .isEqualTo(200);
    publish();
    JsonNode publishedLesson =
        itemWithId(get(treePath, teacher).path("chapters").get(0).path("lessons"), platformLesson);
    assertThat(ids(publishedLesson.path("concepts"))).doesNotContain(p);
    JsonNode archived = itemWithId(get(prerequisitesPath(b), teacher).path("prerequisites"), p);
    assertPlatformLink(archived, "ARCHIVED", "ACTIVE");
    assertThat(
            send(
                    "DELETE",
                    prerequisitesPath(b) + "/" + archived.path("id").asString(),
                    null,
                    teacher,
                    null)
                .statusCode())
        .isEqualTo(204);
    assertThat(get(prerequisitesPath(b), teacher).path("prerequisites").isEmpty()).isTrue();
    assertHistory("PREREQUISITE_REMOVED");
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void retainsButRejectsNewLinksWhenPlatformConceptIsArchivedOrOmitted(boolean omitSubject)
      throws Exception {
    publish();
    assertThat(add(teacher, b, p, "PLATFORM").statusCode()).isEqualTo(204);
    String archived = omitSubject ? API + "/subjects/" + platformSubject : conceptPath(p);
    assertThat(send("POST", archived + "/archive", null, admin, null).statusCode()).isEqualTo(200);
    publish();

    JsonNode links = get(prerequisitesPath(b), teacher).path("prerequisites");
    assertThat(links.size()).isEqualTo(1);
    assertPlatformLink(links.get(0), "ARCHIVED", omitSubject ? "ARCHIVED" : "ACTIVE");
    assertProblem(add(teacher, a, p, "PLATFORM"), 409, "CURRICULUM_PREREQUISITE_CONCEPT_ARCHIVED");
    assertThat(send("DELETE", prerequisitesPath(b) + "/" + p, null, teacher, null).statusCode())
        .isEqualTo(204);
    assertThat(get(prerequisitesPath(b), teacher).path("prerequisites").isEmpty()).isTrue();
    assertHistory("PREREQUISITE_REMOVED");
  }

  @Test
  void hidesNeverPublishedDraftExactlyLikeUnknownIdWithoutWrites() throws Exception {
    publish();
    String draft = createConcept(admin, platformLesson, "Kiến thức nháp");
    HttpResponse<String> unpublished = add(teacher, b, draft, "PLATFORM");
    HttpResponse<String> unknown = add(teacher, b, UUID.randomUUID().toString(), "PLATFORM");
    assertProblem(unpublished, 404, "CURRICULUM_NOT_FOUND");
    assertProblem(unknown, 404, "CURRICULUM_NOT_FOUND");
    assertThat(problemWithoutCorrelation(unpublished))
        .isEqualTo(problemWithoutCorrelation(unknown));
    assertNoPrerequisiteWrites();
  }

  @Test
  void enforcesDuplicateSharedLimitAndDependentStatus() throws Exception {
    publish();
    for (int i = 0; i < 19; i++) {
      String prerequisite = createConcept(teacher, workspaceLesson, "Kiến thức " + i);
      assertThat(add(teacher, b, prerequisite, null).statusCode()).isEqualTo(204);
    }
    assertThat(add(teacher, b, p, "PLATFORM").statusCode()).isEqualTo(204);
    assertProblem(add(teacher, b, p, "PLATFORM"), 409, "CURRICULUM_PREREQUISITE_DUPLICATE");
    assertProblem(add(teacher, b, q, "PLATFORM"), 409, "CURRICULUM_PREREQUISITE_LIMIT");
    assertProblem(add(teacher, b, a, null), 409, "CURRICULUM_PREREQUISITE_LIMIT");
    assertThat(send("POST", conceptPath(a) + "/archive", null, teacher, null).statusCode())
        .isEqualTo(200);
    assertProblem(add(teacher, a, q, "PLATFORM"), 409, "CURRICULUM_PREREQUISITE_CONCEPT_ARCHIVED");
    assertThat(
            send("POST", API + "/subjects/" + workspaceSubject + "/archive", null, teacher, null)
                .statusCode())
        .isEqualTo(200);
    assertProblem(add(teacher, b, q, "PLATFORM"), 409, "CURRICULUM_SUBJECT_ARCHIVED");
  }

  @Test
  void enforcesTenantPermissionAndSourceWithCompatibleDefault() throws Exception {
    publish();
    assertThat(add(null, b, p, "PLATFORM").statusCode()).isEqualTo(401);
    assertThat(add(register("LEARNING"), b, p, "PLATFORM").statusCode()).isEqualTo(403);
    assertProblem(add(register("TEACHING"), b, p, "PLATFORM"), 404, "CURRICULUM_NOT_FOUND");
    for (HttpResponse<String> response :
        List.of(add(admin, q, p, "PLATFORM"), add(teacher, b, p, "FOO"))) {
      assertProblem(response, 422, "CURRICULUM_PREREQUISITE_SOURCE_INVALID");
      assertThat(json.readTree(response.body()).path("errors").get(0).path("field").asString())
          .isEqualTo("/source");
    }
    assertNoPrerequisiteWrites();
    assertThat(add(teacher, b, a, null).statusCode()).isEqualTo(204);
    assertThat(
            get(prerequisitesPath(b), teacher)
                .path("prerequisites")
                .get(0)
                .path("source")
                .asString())
        .isEqualTo("WORKSPACE");
    jdbc.update(
        "UPDATE identity.memberships SET status = 'SUSPENDED' WHERE account_id = ? AND workspace_id = ?",
        teacher.accountId(),
        teacher.workspaceId());
    assertThat(add(teacher, b, p, "PLATFORM").statusCode()).isEqualTo(403);
  }

  @Test
  void preventsHardDeletionOfEitherReferencedConcept() throws Exception {
    publish();
    assertThat(add(teacher, b, p, "PLATFORM").statusCode()).isEqualTo(204);

    assertProblem(
        send("DELETE", conceptPath(p), null, admin, null), 409, "CURRICULUM_CONCEPT_IN_USE");
    assertProblem(
        send("DELETE", conceptPath(b), null, teacher, null), 409, "CURRICULUM_CONCEPT_IN_USE");
  }

  @Test
  void rejectsReleasedConceptWhenItsIdentityWasDeletedBeforeLinking() throws Exception {
    publish();
    assertThat(send("DELETE", conceptPath(p), null, admin, null).statusCode()).isEqualTo(204);

    assertProblem(add(teacher, b, p, "PLATFORM"), 409, "CURRICULUM_PREREQUISITE_CONCEPT_ARCHIVED");
    assertNoPrerequisiteWrites();
  }

  @Test
  void addsShortestUpstreamPlatformLeavesAndLeavesDownstreamTraversalIntact() throws Exception {
    assertThat(add(admin, p, q, "WORKSPACE").statusCode()).isEqualTo(204);
    publish();
    assertThat(add(teacher, b, a, null).statusCode()).isEqualTo(204);
    String downstream = chainPath(a, "DOWNSTREAM", 3);
    JsonNode before = get(downstream, teacher);
    assertThat(add(teacher, a, p, "PLATFORM").statusCode()).isEqualTo(204);

    JsonNode depthOne = get(chainPath(b, "UPSTREAM", 1), teacher).path("items");
    assertThat(depthOne.size()).isEqualTo(1);
    assertChainItem(depthOne.get(0), a, "WORKSPACE", 1);
    JsonNode depthTwo = get(chainPath(b, "UPSTREAM", 2), teacher).path("items");
    assertThat(depthTwo.size()).isEqualTo(2);
    assertChainItem(depthTwo.get(0), p, "PLATFORM", 2);
    assertChainItem(depthTwo.get(1), a, "WORKSPACE", 1);
    assertThat(get(chainPath(b, "UPSTREAM", 3), teacher).path("items")).isEqualTo(depthTwo);
    assertThat(add(teacher, b, p, "PLATFORM").statusCode()).isEqualTo(204);
    JsonNode deduplicated = get(chainPath(b, "UPSTREAM", 3), teacher).path("items");
    assertThat(deduplicated.size()).isEqualTo(2);
    assertChainItem(deduplicated.get(0), p, "PLATFORM", 1);
    assertThat(get(downstream, teacher)).isEqualTo(before);
    assertThat(before.path("items").size()).isEqualTo(1);
    assertChainItem(before.path("items").get(0), b, "WORKSPACE", 1);
  }

  private JsonNode problemWithoutCorrelation(HttpResponse<String> response) throws Exception {
    ObjectNode problem = (ObjectNode) json.readTree(response.body());
    problem.remove("correlationId");
    return problem;
  }

  private void assertNoPrerequisiteWrites() throws Exception {
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM curriculum.concept_platform_prerequisites WHERE workspace_id = ?",
                Integer.class,
                teacher.workspaceId()))
        .isZero();
    JsonNode entries = get(conceptPath(b) + "/changes", teacher).path("items");
    assertThat(entries.size()).isEqualTo(1);
    assertThat(entries.get(0).path("action").asString()).isEqualTo("CREATED");
  }

  private void assertPlatformLink(JsonNode link, String status, String subjectStatus) {
    assertThat(link.path("id").asString()).isEqualTo(p);
    assertThat(link.path("source").asString()).isEqualTo("PLATFORM");
    assertThat(link.path("name").asString()).isEqualTo(PUBLISHED_NAME);
    assertThat(link.path("status").asString()).isEqualTo(status);
    assertThat(link.path("lessonId").asString()).isEqualTo(platformLesson);
    assertThat(link.path("lessonName").asString()).isEqualTo(LESSON_NAME);
    assertThat(link.path("subjectId").asString()).isEqualTo(platformSubject);
    assertThat(link.path("subjectName").asString()).isEqualTo(platformSubjectName);
    assertThat(link.path("subjectGradeLevel").asString()).isEqualTo("Lớp 10");
    assertThat(link.path("subjectStatus").asString()).isEqualTo(subjectStatus);
  }

  private void assertHistory(String action) throws Exception {
    for (JsonNode item : get(conceptPath(b) + "/changes", teacher).path("items")) {
      if (action.equals(item.path("action").asString())
          && p.equals(item.path("relatedNodeId").asString())) {
        assertThat(item.path("relatedName").asString()).isEqualTo(PUBLISHED_NAME);
        return;
      }
    }
    throw new AssertionError("Missing " + action + " for platform prerequisite " + p);
  }

  private static void assertChainItem(JsonNode item, String id, String source, int depth) {
    assertThat(item.path("concept").path("id").asString()).isEqualTo(id);
    assertThat(item.path("concept").path("source").asString()).isEqualTo(source);
    assertThat(item.path("depth").asInt()).isEqualTo(depth);
  }

  private void publish() throws Exception {
    JsonNode releases = get(RELEASES + "?size=1", admin).path("items");
    int version = releases.isEmpty() ? 0 : releases.get(0).path("version").asInt();
    HttpResponse<String> response =
        send(
            "POST",
            RELEASES,
            "{\"note\":\"Phát hành kiểm thử\",\"expectedVersion\":" + version + "}",
            admin,
            null);
    assertThat(response.statusCode()).isEqualTo(201);
  }

  private JsonNode get(String path, Account account) throws Exception {
    HttpResponse<String> response = send("GET", path, null, account, null);
    assertThat(response.statusCode()).isEqualTo(200);
    return data(response);
  }

  private String createLesson(Account account, String subject, String name) throws Exception {
    String chapter = createTopic(account, subject, null, "Chương");
    return createTopic(account, subject, chapter, name);
  }

  private String createConcept(Account account, String lesson, String name) throws Exception {
    HttpResponse<String> response =
        send(
            "POST",
            API + "/topics/" + lesson + "/concepts",
            "{\"name\":\"" + name + "\"}",
            account,
            null);
    assertThat(response.statusCode()).isEqualTo(201);
    return data(response).path("id").asString();
  }

  private HttpResponse<String> add(
      Account account, String dependent, String prerequisite, String source) throws Exception {
    ObjectNode body = json.createObjectNode().put("prerequisiteId", prerequisite);
    if (source != null) body.put("source", source);
    return send("POST", prerequisitesPath(dependent), body.toString(), account, null);
  }

  private static String conceptPath(String concept) {
    return API + "/concepts/" + concept;
  }

  private static String prerequisitesPath(String concept) {
    return conceptPath(concept) + "/prerequisites";
  }

  private static String platformTreePath(String subject) {
    return PLATFORM_SUBJECTS + "/" + subject + "/tree";
  }

  private static List<String> ids(JsonNode items) {
    return items.values().stream().map(item -> item.path("id").asString()).toList();
  }

  private static JsonNode itemWithId(JsonNode items, String id) {
    return items.values().stream()
        .filter(item -> id.equals(item.path("id").asString()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("Missing item " + id));
  }

  private static String chainPath(String concept, String direction, int depth) {
    return conceptPath(concept) + "/prerequisite-chain?direction=" + direction + "&depth=" + depth;
  }
}
