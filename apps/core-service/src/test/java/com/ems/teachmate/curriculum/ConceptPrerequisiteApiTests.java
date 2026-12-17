package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import com.ems.teachmate.curriculum.domain.model.PlatformWorkspace;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class ConceptPrerequisiteApiTests extends CurriculumApiTestSupport {
  private Account teacher;
  private String subjectId;
  private String a;
  private String b;

  @BeforeEach
  void tree() throws Exception {
    teacher = register("TEACHING");
    subjectId = createSubject(teacher, "Toán");
    String chapter = createTopic(teacher, subjectId, null, "Chương");
    String lesson = createTopic(teacher, subjectId, chapter, "Bài");
    a = concept(lesson, "A");
    b = concept(lesson, "B");
  }

  private String concept(String lesson, String name) throws Exception {
    return data(send(
            "POST",
            API + "/topics/" + lesson + "/concepts",
            "{\"name\":\"" + name + "\"}",
            teacher,
            null))
        .path("id")
        .asString();
  }

  private String path() {
    return API + "/concepts/" + b + "/prerequisites";
  }

  private HttpResponse<String> add(Account actor, String prerequisite) throws Exception {
    return send("POST", path(), "{\"prerequisiteId\":\"" + prerequisite + "\"}", actor, null);
  }

  @Test
  void writesReturnNoContentAndHistoryExposesTheRelatedSnapshot() throws Exception {
    HttpResponse<String> added = add(teacher, a);
    assertThat(added.statusCode()).isEqualTo(204);
    assertThat(added.body()).isEmpty();
    String history = send("GET", API + "/concepts/" + b + "/changes", null, teacher, null).body();
    assertThat(history)
        .contains("PREREQUISITE_ADDED", "\"relatedNodeId\":\"" + a + "\"", "\"relatedName\":\"A\"");
    HttpResponse<String> removed = send("DELETE", path() + "/" + a, null, teacher, null);
    assertThat(removed.statusCode()).isEqualTo(204);
    assertThat(removed.body()).isEmpty();
    assertProblem(
        send("DELETE", path() + "/" + a, null, teacher, null), 404, "CURRICULUM_NOT_FOUND");
  }

  @Test
  void enforcesAuthenticationPermissionAndTenantIsolation() throws Exception {
    assertThat(add(null, a).statusCode()).isEqualTo(401);
    assertThat(send("DELETE", path() + "/" + a, null, null, null).statusCode()).isEqualTo(401);
    Account student = register("LEARNING");
    assertThat(add(student, a).statusCode()).isEqualTo(403);
    assertThat(send("DELETE", path() + "/" + a, null, student, null).statusCode()).isEqualTo(403);
    Account other = register("TEACHING");
    assertProblem(add(other, a), 404, "CURRICULUM_NOT_FOUND");
    assertProblem(send("DELETE", path() + "/" + a, null, other, null), 404, "CURRICULUM_NOT_FOUND");
    assertProblem(add(teacher, UUID.randomUUID().toString()), 404, "CURRICULUM_NOT_FOUND");
    HttpResponse<String> hidden =
        send(
            "POST",
            API + "/concepts/" + a + "/prerequisites",
            "{\"prerequisiteId\":\"" + b + "\"}",
            other,
            null);
    assertProblem(hidden, 404, "CURRICULUM_NOT_FOUND");
    assertThat(hidden.body()).doesNotContain(b);
  }

  @Test
  void readsSortedDirectLinksAndChainsWithReadOnlyPermission() throws Exception {
    String subject = createSubject(teacher, "Chuỗi");
    String chapter = createTopic(teacher, subject, null, "Chương");
    String lesson = createTopic(teacher, subject, chapter, "Bài");
    String c = concept(lesson, "alpha");
    String d = concept(lesson, "Beta");
    String e = concept(lesson, "gamma");
    String f = concept(lesson, "delta");
    for (String[] edge : new String[][] {{c, d}, {d, e}, {e, f}, {c, e}})
      assertThat(
              send(
                      "POST",
                      API + "/concepts/" + edge[1] + "/prerequisites",
                      "{\"prerequisiteId\":\"" + edge[0] + "\"}",
                      teacher,
                      null)
                  .statusCode())
          .isEqualTo(204);
    send("POST", API + "/concepts/" + c + "/archive", null, teacher, null);
    Account reader = register("LEARNING");
    addMembership(reader.accountId(), teacher.workspaceId(), "STUDENT");
    reader = login(reader);
    assertThat(
            send(
                    "POST",
                    API + "/concepts/" + e + "/prerequisites",
                    "{\"prerequisiteId\":\"" + c + "\"}",
                    reader,
                    teacher.workspaceId())
                .statusCode())
        .isEqualTo(403);
    String direct = API + "/concepts/" + e + "/prerequisites";
    java.net.http.HttpResponse<String> response =
        send("GET", direct, null, reader, teacher.workspaceId());
    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(data(response).path("prerequisites").get(0).path("id").asString()).isEqualTo(c);
    assertThat(data(response).path("prerequisites").get(0).path("status").asString())
        .isEqualTo("ARCHIVED");
    assertThat(data(response).path("prerequisites").get(1).path("id").asString()).isEqualTo(d);
    assertThat(data(response).path("dependents").get(0).path("id").asString()).isEqualTo(f);
    String chain = API + "/concepts/" + f + "/prerequisite-chain";
    assertThat(data(send("GET", chain, null, reader, teacher.workspaceId())).path("items").size())
        .isEqualTo(1);
    assertThat(
            data(send(
                    "GET",
                    chain + "?direction=UPSTREAM&depth=3",
                    null,
                    reader,
                    teacher.workspaceId()))
                .path("items")
                .size())
        .isEqualTo(3);
    assertThat(
            data(send(
                    "GET",
                    API + "/concepts/" + c + "/prerequisite-chain?direction=DOWNSTREAM&depth=10",
                    null,
                    reader,
                    teacher.workspaceId()))
                .path("items")
                .size())
        .isEqualTo(3);
    for (String query : new String[] {"depth=0", "depth=11", "depth=abc", "direction=SIDEWAYS"})
      assertProblem(
          send("GET", chain + "?" + query, null, reader, teacher.workspaceId()),
          422,
          "CURRICULUM_PREREQUISITE_CHAIN_INVALID");
    Account foreign = register("TEACHING");
    assertProblem(send("GET", direct, null, foreign, null), 404, "CURRICULUM_NOT_FOUND");
    assertProblem(send("GET", chain, null, foreign, null), 404, "CURRICULUM_NOT_FOUND");
  }

  @Test
  void crossSubjectLinksExposeBothSubjectsAndRecordChangesOnDependent() throws Exception {
    String subject = createSubject(teacher, "Vật lí");
    String chapter = createTopic(teacher, subject, null, "Chương");
    String lesson = createTopic(teacher, subject, chapter, "Bài nền tảng");
    String prerequisite = concept(lesson, "Đạo hàm");
    assertThat(add(teacher, prerequisite).statusCode()).isEqualTo(204);
    HttpResponse<String> linksResponse = send("GET", path(), null, teacher, null);
    assertThat(linksResponse.statusCode()).isEqualTo(200);
    JsonNode links = data(linksResponse).path("prerequisites");
    assertThat(links).hasSize(1);
    JsonNode link = links.get(0);
    assertThat(link.path("id").asString()).isEqualTo(prerequisite);
    assertThat(link.path("name").asString()).isEqualTo("Đạo hàm");
    assertThat(link.path("subjectId").asString()).isEqualTo(subject);
    assertThat(link.path("subjectName").asString()).isEqualTo("Vật lí");
    assertThat(link.path("subjectGradeLevel").asString()).isEqualTo("Lớp 10");
    assertThat(link.path("subjectStatus").asString()).isEqualTo("ACTIVE");
    assertThat(link.path("lessonId").asString()).isEqualTo(lesson);
    String linkedConceptPath = API + "/concepts/" + link.path("id").asString() + "/prerequisites";
    HttpResponse<String> linkedConceptResponse =
        send("GET", linkedConceptPath, null, teacher, null);
    assertThat(linkedConceptResponse.statusCode()).isEqualTo(200);
    JsonNode dependents = data(linkedConceptResponse).path("dependents");
    assertThat(dependents).hasSize(1);
    JsonNode dependent = dependents.get(0);
    assertThat(dependent.path("id").asString()).isEqualTo(b);
    assertThat(dependent.path("subjectId").asString()).isEqualTo(subjectId);
    assertThat(dependent.path("subjectName").asString()).isEqualTo("Toán");
    assertThat(dependent.path("subjectGradeLevel").asString()).isEqualTo("Lớp 10");
    assertThat(dependent.path("subjectStatus").asString()).isEqualTo("ACTIVE");
    assertThat(send("GET", API + "/concepts/" + b + "/changes", null, teacher, null).body())
        .contains("PREREQUISITE_ADDED", "\"relatedNodeId\":\"" + prerequisite + "\"", "Đạo hàm");
  }

  @Test
  void addsPrerequisiteFromAnotherActiveSubjectsLessonTree() throws Exception {
    String subject = createSubject(teacher, "Vật lí");
    String chapter = createTopic(teacher, subject, null, "Chương");
    String lesson = createTopic(teacher, subject, chapter, "Bài nền tảng");
    String prerequisite = concept(lesson, "Vận tốc");
    String archived = createSubject(teacher, "Hóa học");
    assertThat(
            send("POST", API + "/subjects/" + archived + "/archive", null, teacher, null)
                .statusCode())
        .isEqualTo(200);

    HttpResponse<String> listResponse =
        send("GET", API + "/subjects?status=ACTIVE", null, teacher, null);
    assertThat(listResponse.statusCode()).isEqualTo(200);
    JsonNode subjects = data(listResponse);
    assertThat(subjects)
        .extracting(item -> item.path("id").asString())
        .containsExactlyInAnyOrder(subjectId, subject);

    HttpResponse<String> treeResponse =
        send("GET", API + "/subjects/" + subject + "/tree", null, teacher, null);
    assertThat(treeResponse.statusCode()).isEqualTo(200);
    JsonNode candidateTree = data(treeResponse);
    assertThat(candidateTree.path("subject").path("id").asString()).isEqualTo(subject);
    JsonNode candidateLesson = candidateTree.path("chapters").path(0).path("lessons").path(0);
    assertThat(candidateLesson.path("id").asString()).isEqualTo(lesson);
    JsonNode candidate = candidateLesson.path("concepts").path(0);
    assertThat(candidate.path("id").asString()).isEqualTo(prerequisite);
    assertThat(candidate.path("status").asString()).isEqualTo("ACTIVE");

    assertThat(add(teacher, candidate.path("id").asString()).statusCode()).isEqualTo(204);
    HttpResponse<String> linksResponse = send("GET", path(), null, teacher, null);
    assertThat(linksResponse.statusCode()).isEqualTo(200);
    assertThat(data(linksResponse).path("prerequisites"))
        .extracting(item -> item.path("id").asString(), item -> item.path("subjectId").asString())
        .containsExactly(tuple(prerequisite, subject));
  }

  @Test
  void hidesActualForeignPrerequisiteWhileDependentIsOwned() throws Exception {
    Account other = register("TEACHING");
    String subject = createSubject(other, "Lý");
    String chapter = createTopic(other, subject, null, "Chương");
    String lesson = createTopic(other, subject, chapter, "Bài");
    String foreign =
        data(send(
                "POST",
                API + "/topics/" + lesson + "/concepts",
                "{\"name\":\"Foreign\"}",
                other,
                null))
            .path("id")
            .asString();
    assertProblem(add(teacher, foreign), 404, "CURRICULUM_NOT_FOUND");
    assertThat(data(send("GET", path(), null, teacher, null)).path("prerequisites").size())
        .isZero();
  }

  @Test
  void allowsCrossSubjectPrerequisitesInPlatformDraftWorkspace() throws Exception {
    UUID platform = PlatformWorkspace.ID;
    addMembership(teacher.accountId(), platform, "SYSTEM_ADMIN");
    Account admin = login(teacher);
    teacher =
        new Account(
            admin.accountId(), admin.email(), admin.password(), admin.accessToken(), platform);
    String firstSubject = createSubject(teacher, "Toán 11 TM-203");
    String firstChapter = createTopic(teacher, firstSubject, null, "Chương");
    String first = concept(createTopic(teacher, firstSubject, firstChapter, "Bài"), "Đạo hàm");
    String secondSubject = createSubject(teacher, "Toán 12 TM-203");
    String secondChapter = createTopic(teacher, secondSubject, null, "Chương");
    b = concept(createTopic(teacher, secondSubject, secondChapter, "Bài"), "Tích phân");
    assertThat(add(teacher, first).statusCode()).isEqualTo(204);
    assertThat(
            data(send("GET", path(), null, teacher, null))
                .path("prerequisites")
                .get(0)
                .path("subjectId")
                .asString())
        .isEqualTo(firstSubject);
  }

  @Test
  void archivedPrerequisiteSubjectRemainsVisibleAndRemovableWithHistory() throws Exception {
    String subject = createSubject(teacher, "Lý");
    String chapter = createTopic(teacher, subject, null, "Chương");
    String other = concept(createTopic(teacher, subject, chapter, "Bài"), "Nền tảng");
    assertThat(add(teacher, other).statusCode()).isEqualTo(204);
    assertThat(
            send("POST", API + "/subjects/" + subject + "/archive", null, teacher, null)
                .statusCode())
        .isEqualTo(200);
    assertThat(
            data(send("GET", path(), null, teacher, null))
                .path("prerequisites")
                .get(0)
                .path("subjectStatus")
                .asString())
        .isEqualTo("ARCHIVED");
    assertThat(
            data(send(
                    "GET",
                    API + "/concepts/" + b + "/prerequisite-chain?depth=10",
                    null,
                    teacher,
                    null))
                .path("items")
                .get(0)
                .path("concept")
                .path("subjectStatus")
                .asString())
        .isEqualTo("ARCHIVED");
    assertThat(send("DELETE", path() + "/" + other, null, teacher, null).statusCode())
        .isEqualTo(204);
    assertThat(send("GET", API + "/concepts/" + b + "/changes", null, teacher, null).body())
        .contains("PREREQUISITE_REMOVED", "\"relatedNodeId\":\"" + other + "\"", "Nền tảng");
    assertProblem(add(teacher, other), 409, "CURRICULUM_PREREQUISITE_SUBJECT_ARCHIVED");
    assertThat(data(send("GET", path(), null, teacher, null)).path("prerequisites").size())
        .isZero();
    assertProblem(
        send(
            "POST",
            API + "/concepts/" + other + "/prerequisites",
            "{\"prerequisiteId\":\"" + a + "\"}",
            teacher,
            null),
        409,
        "CURRICULUM_SUBJECT_ARCHIVED");
  }

  @Test
  void rejectsCycleThroughTwoSubjectsAndReadsItSafelyIfInsertedDirectly() throws Exception {
    String subject = createSubject(teacher, "Lý");
    String chapter = createTopic(teacher, subject, null, "Chương");
    String c = concept(createTopic(teacher, subject, chapter, "Bài"), "C");
    assertThat(add(teacher, c).statusCode()).isEqualTo(204);
    assertThat(
            send(
                    "POST",
                    API + "/concepts/" + c + "/prerequisites",
                    "{\"prerequisiteId\":\"" + a + "\"}",
                    teacher,
                    null)
                .statusCode())
        .isEqualTo(204);
    assertProblem(
        send(
            "POST",
            API + "/concepts/" + a + "/prerequisites",
            "{\"prerequisiteId\":\"" + b + "\"}",
            teacher,
            null),
        409,
        "CURRICULUM_PREREQUISITE_CYCLE");
    assertThat(
            data(send("GET", API + "/concepts/" + a + "/prerequisites", null, teacher, null))
                .path("prerequisites")
                .size())
        .isZero();

    // Simulate inconsistent data by bypassing the write service.
    assertThat(
            jdbc.update(
                """
                INSERT INTO curriculum.concept_prerequisites
                  (workspace_id, subject_id, prerequisite_subject_id, prerequisite_id,
                   concept_id, created_by, created_at)
                VALUES (?, ?, ?, ?, ?, ?, now())
                """,
                teacher.workspaceId(),
                UUID.fromString(subjectId),
                UUID.fromString(subjectId),
                UUID.fromString(b),
                UUID.fromString(a),
                teacher.accountId()))
        .isEqualTo(1);

    assertThat(readChainFromA("UPSTREAM"))
        .containsExactlyInAnyOrder(tuple(b, subjectId, 1), tuple(c, subject, 2));
    assertThat(readChainFromA("DOWNSTREAM"))
        .containsExactlyInAnyOrder(tuple(c, subject, 1), tuple(b, subjectId, 2));
  }

  private List<Tuple> readChainFromA(String direction) throws Exception {
    HttpResponse<String> response =
        send(
            "GET",
            API + "/concepts/" + a + "/prerequisite-chain?direction=" + direction + "&depth=10",
            null,
            teacher,
            null);
    assertThat(response.statusCode()).isEqualTo(200);
    List<Tuple> links = new ArrayList<>();
    for (JsonNode item : data(response).path("items")) {
      JsonNode concept = item.path("concept");
      links.add(
          tuple(
              concept.path("id").asString(),
              concept.path("subjectId").asString(),
              item.path("depth").asInt()));
    }
    return links;
  }

  @Test
  void rejectsAMissingPrerequisiteId() throws Exception {
    assertProblem(
        send("POST", path(), "{}", teacher, null), 422, "CURRICULUM_PREREQUISITE_REQUIRED");
  }

  @Test
  void reportsStableValidationAndConflictCodes() throws Exception {
    assertProblem(add(teacher, b), 422, "CURRICULUM_PREREQUISITE_SELF");
    assertThat(add(teacher, a).statusCode()).isEqualTo(204);
    assertProblem(add(teacher, a), 409, "CURRICULUM_PREREQUISITE_DUPLICATE");
    assertProblem(
        send(
            "POST",
            API + "/concepts/" + a + "/prerequisites",
            "{\"prerequisiteId\":\"" + b + "\"}",
            teacher,
            null),
        409,
        "CURRICULUM_PREREQUISITE_CYCLE");
    String subject = createSubject(teacher, "Lý");
    String chapter = createTopic(teacher, subject, null, "Chương");
    String other = concept(createTopic(teacher, subject, chapter, "Bài"), "C");
    assertThat(add(teacher, other).statusCode()).isEqualTo(204);
    assertThat(data(send("GET", path(), null, teacher, null)).path("prerequisites").toString())
        .contains("Lý", "subjectId", "subjectGradeLevel", "subjectStatus");
    assertThat(
            data(send("GET", API + "/concepts/" + other + "/prerequisites", null, teacher, null))
                .path("dependents")
                .get(0)
                .path("subjectName")
                .asString())
        .isEqualTo("Toán");
    send("POST", API + "/concepts/" + a + "/archive", null, teacher, null);
    assertProblem(add(teacher, a), 409, "CURRICULUM_PREREQUISITE_CONCEPT_ARCHIVED");
    assertThat(send("DELETE", path() + "/" + a, null, teacher, null).statusCode()).isEqualTo(204);
  }
}
