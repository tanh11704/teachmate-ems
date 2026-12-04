package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class ConceptSearchApiTests extends CurriculumApiTestSupport {
  private static final String SEARCH = API + "/concepts";

  @Test
  void matchesVietnameseCaseWithinOneSubjectIncludingArchivedConcepts() throws Exception {
    Account teacher = register("TEACHING");
    String subject = createSubject(teacher, "Toán");
    String chapter = createTopic(teacher, subject, null, "Chương 1");
    String lesson = createTopic(teacher, subject, chapter, "Bài 1");
    String basic = createConcept(teacher, lesson, "Đạo hàm cơ bản");
    String composite = createConcept(teacher, lesson, "đạo hàm hợp");
    createConcept(teacher, lesson, "Tích phân");
    assertThat(
            send("POST", SEARCH + "/" + composite + "/archive", null, teacher, null).statusCode())
        .isEqualTo(200);

    String secondSubject = createSubject(teacher, "Toán nâng cao");
    createConcept(teacher, createLesson(teacher, secondSubject), "Đạo hàm nâng cao");
    assertThat(
            send("POST", API + "/subjects/" + subject + "/archive", null, teacher, null)
                .statusCode())
        .isEqualTo(200);

    JsonNode results = search(teacher, null, subject, " ĐẠO HÀM ");
    assertThat(names(results)).containsExactly("Đạo hàm cơ bản", "đạo hàm hợp");
    assertThat(results.get(0).path("id").asString()).isEqualTo(basic);
    assertThat(results.get(0).path("status").asString()).isEqualTo("ACTIVE");
    assertThat(results.get(1).path("id").asString()).isEqualTo(composite);
    assertThat(results.get(1).path("status").asString()).isEqualTo("ARCHIVED");
    for (JsonNode result : results) {
      assertThat(result.path("subjectId").asString()).isEqualTo(subject);
      assertThat(result.path("chapterId").asString()).isEqualTo(chapter);
      assertThat(result.path("chapterName").asString()).isEqualTo("Chương 1");
      assertThat(result.path("lessonId").asString()).isEqualTo(lesson);
      assertThat(result.path("lessonName").asString()).isEqualTo("Bài 1");
    }
    assertThat(names(search(teacher, null, subject, "dao ham"))).isEmpty();
  }

  @Test
  void appliesLimitAfterOrderingChaptersLessonsAndConcepts() throws Exception {
    Account teacher = register("TEACHING");
    String subject = createSubject(teacher, "Toán");
    String chapter = createTopic(teacher, subject, null, "Chương cũ");
    createConcept(teacher, createTopic(teacher, subject, chapter, "Bài cũ"), "Hàm cũ");
    String firstChapter = createTopic(teacher, subject, null, "Chương mới");
    String lesson = createTopic(teacher, subject, firstChapter, "Bài cũ");
    createConcept(teacher, lesson, "Hàm phụ");
    String firstLesson = createTopic(teacher, subject, firstChapter, "Bài mới");

    List<String> expectedOrder = new ArrayList<>();
    for (int index = 23; index >= 1; index--) {
      String name = "Hàm " + index;
      createConcept(teacher, firstLesson, name);
      expectedOrder.add(name);
    }
    expectedOrder.add("Hàm phụ");
    expectedOrder.add("Hàm cũ");
    reorder(
        teacher,
        API + "/subjects/" + subject + "/topics/order",
        Map.of("topicIds", List.of(firstChapter, chapter)));
    reorder(
        teacher,
        API + "/subjects/" + subject + "/topics/order",
        Map.of("parentId", firstChapter, "topicIds", List.of(firstLesson, lesson)));

    String path = searchPath(subject, "hàm");
    assertThat(names(search(teacher, null, subject, "hàm")))
        .containsExactlyElementsOf(expectedOrder.subList(0, 20));
    assertThat(names(read(teacher, null, path + "&limit=")))
        .containsExactlyElementsOf(expectedOrder.subList(0, 20));
    assertThat(names(read(teacher, null, path + "&limit=1"))).containsExactly("Hàm 23");
    assertThat(names(read(teacher, null, path + "&limit=50")))
        .containsExactlyElementsOf(expectedOrder);
  }

  @Test
  void treatsWildcardsAndBackslashesAsLiteralCharacters() throws Exception {
    Account teacher = register("TEACHING");
    String subject = createSubject(teacher, "Toán");
    String lesson = createLesson(teacher, subject);
    createConcept(teacher, lesson, "Tích phân");
    assertThat(names(search(teacher, null, subject, "%"))).isEmpty();
    assertThat(names(search(teacher, null, subject, "_"))).isEmpty();
    assertThat(names(search(teacher, null, subject, "\0"))).isEmpty();

    createConcept(teacher, lesson, "Ký hiệu %_\\");
    assertThat(names(search(teacher, null, subject, "%_\\"))).containsExactly("Ký hiệu %_\\");
  }

  @Test
  void isolatesWorkspacesAndRequiresCurrentMembershipAndPermission() throws Exception {
    Account owner = register("TEACHING");
    String subject = createSubject(owner, "Toán");
    createConcept(owner, createLesson(owner, subject), "Hàm riêng của chủ sở hữu");
    String path = searchPath(subject, "hàm");

    Account other = register("TEACHING");
    String ownSubject = createSubject(other, "Toán");
    createConcept(other, createLesson(other, ownSubject), "Hàm của giáo viên khác");
    HttpResponse<String> hidden = send("GET", path, null, other, null);
    assertProblem(hidden, 404, "CURRICULUM_NOT_FOUND");
    assertThat(hidden.body()).doesNotContain("Hàm riêng của chủ sở hữu");
    assertThat(names(search(other, null, ownSubject, "hàm")))
        .containsExactly("Hàm của giáo viên khác");
    assertProblem(
        send("GET", path, null, other, owner.workspaceId()), 403, "CROSS_TENANT_ACCESS_DENIED");
    assertProblem(sendWithoutTenant("GET", path, owner), 400, "TENANT_CONTEXT_REQUIRED");
    assertThat(send("GET", path, null, null, null).statusCode()).isEqualTo(401);

    Account student = register("LEARNING");
    addMembership(student.accountId(), owner.workspaceId(), "STUDENT");
    student = login(student);
    assertThat(names(read(student, owner.workspaceId(), path)))
        .containsExactly("Hàm riêng của chủ sở hữu");
    jdbc.update(
        """
        INSERT INTO identity.account_permission_overrides
            (account_id, workspace_id, permission_code, effect) VALUES (?, ?, 'CONTENT_READ', 'DENY')
        """,
        student.accountId(),
        owner.workspaceId());
    assertProblem(send("GET", path, null, student, owner.workspaceId()), 403, "ACCESS_DENIED");
    jdbc.update(
        "DELETE FROM identity.account_permission_overrides WHERE account_id = ? AND workspace_id = ?",
        student.accountId(),
        owner.workspaceId());
    jdbc.update(
        "UPDATE identity.memberships SET status = 'SUSPENDED' WHERE account_id = ? AND workspace_id = ?",
        student.accountId(),
        owner.workspaceId());
    assertProblem(send("GET", path, null, student, owner.workspaceId()), 403, "ACCESS_DENIED");
  }

  @Test
  void returnsProblemDetailsForInvalidSearchParameters() throws Exception {
    Account teacher = register("TEACHING");
    String subject = createSubject(teacher, "Toán");
    String withoutQuery = SEARCH + "?subjectId=" + subject;
    String path = searchPath(subject, "hàm");

    assertInvalid(teacher, SEARCH + "?q=test", "/subjectId");
    assertInvalid(teacher, withoutQuery, "/q");
    assertInvalid(teacher, withoutQuery + "&q=", "/q");
    assertInvalid(teacher, searchPath(subject, " \t "), "/q");
    assertInvalid(teacher, searchPath(subject, "a".repeat(161)), "/q");
    assertInvalid(teacher, path + "&limit=-1", "/limit");
    assertInvalid(teacher, path + "&limit=0", "/limit");
    assertInvalid(teacher, path + "&limit=51", "/limit");
    assertProblem(
        send("GET", searchPath("not-a-uuid", "hàm"), null, teacher, null), 400, "INVALID_REQUEST");
    assertProblem(send("GET", path + "&limit=abc", null, teacher, null), 400, "INVALID_REQUEST");
    assertProblem(
        send("GET", searchPath(UUID.randomUUID().toString(), "hàm"), null, teacher, null),
        404,
        "CURRICULUM_NOT_FOUND");
  }

  private void assertInvalid(Account account, String path, String pointer) throws Exception {
    HttpResponse<String> response = send("GET", path, null, account, null);
    assertProblem(response, 422, "CURRICULUM_CONCEPT_SEARCH_INVALID");
    JsonNode violation = json.readTree(response.body()).path("errors").get(0);
    assertThat(violation.path("field").asString()).isEqualTo(pointer);
    assertThat(violation.path("code").asString()).isEqualTo("CURRICULUM_CONCEPT_SEARCH_INVALID");
  }

  private JsonNode search(Account account, UUID workspace, String subject, String q)
      throws Exception {
    return read(account, workspace, searchPath(subject, q));
  }

  private JsonNode read(Account account, UUID workspace, String path) throws Exception {
    HttpResponse<String> response = send("GET", path, null, account, workspace);
    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode results = data(response);
    assertThat(results.isArray()).isTrue();
    return results;
  }

  private static String searchPath(String subject, String q) {
    return SEARCH + "?subjectId=" + subject + "&q=" + URLEncoder.encode(q, StandardCharsets.UTF_8);
  }

  private String createLesson(Account teacher, String subject) throws Exception {
    String chapter = createTopic(teacher, subject, null, "Chương 1");
    return createTopic(teacher, subject, chapter, "Bài 1");
  }

  private String createConcept(Account teacher, String lesson, String name) throws Exception {
    HttpResponse<String> response =
        send(
            "POST",
            API + "/topics/" + lesson + "/concepts",
            json.writeValueAsString(Map.of("name", name)),
            teacher,
            null);
    assertThat(response.statusCode()).isEqualTo(201);
    return data(response).path("id").asString();
  }

  private void reorder(Account teacher, String path, Map<String, Object> body) throws Exception {
    assertThat(send("PUT", path, json.writeValueAsString(body), teacher, null).statusCode())
        .isEqualTo(200);
  }

  private static List<String> names(JsonNode items) {
    return StreamSupport.stream(items.spliterator(), false)
        .map(item -> item.path("name").asString())
        .toList();
  }
}
