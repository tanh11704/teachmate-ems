package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class SubjectTreeApiTests extends CurriculumApiTestSupport {
  @Test
  void returnsEveryLevelInDisplayOrderIncludingEmptyBranches() throws Exception {
    Account teacher = register("TEACHING");
    String subject = createSubject(teacher, "Toán");
    String first = createTopic(teacher, subject, null, "Chương 1");
    String second = createTopic(teacher, subject, null, "Chương 2");
    String lessonA = createTopic(teacher, subject, first, "Bài A");
    String lessonB = createTopic(teacher, subject, first, "Bài B");
    String conceptX = createConcept(teacher, lessonA, "Concept X");
    String conceptY = createConcept(teacher, lessonA, "Concept Y");
    jdbc.update(
        "UPDATE curriculum.concepts SET status = 'ARCHIVED' WHERE id = ? AND workspace_id = ?",
        UUID.fromString(conceptY),
        teacher.workspaceId());

    reorder(
        teacher,
        "/subjects/" + subject + "/topics/order",
        "{\"parentId\":null,\"topicIds\":" + ids(second, first) + "}");
    reorder(
        teacher,
        "/subjects/" + subject + "/topics/order",
        "{\"parentId\":\"" + first + "\",\"topicIds\":" + ids(lessonB, lessonA) + "}");
    reorder(
        teacher,
        "/topics/" + lessonA + "/concepts/order",
        "{\"conceptIds\":" + ids(conceptY, conceptX) + "}");

    HttpResponse<String> response =
        send("GET", API + "/subjects/" + subject + "/tree", null, teacher, null);
    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode tree = data(response);
    assertThat(tree.path("subject").path("name").asString()).isEqualTo("Toán");
    JsonNode chapters = tree.path("chapters");
    assertThat(names(chapters)).containsExactly("Chương 2", "Chương 1");
    assertThat(chapters.get(0).path("lessons")).isEmpty();
    JsonNode lessons = chapters.get(1).path("lessons");
    assertThat(names(lessons)).containsExactly("Bài B", "Bài A");
    assertThat(lessons.get(0).path("concepts")).isEmpty();
    assertThat(names(lessons.get(1).path("concepts"))).containsExactly("Concept Y", "Concept X");
    assertThat(lessons.get(1).path("concepts").get(0).path("status").asString())
        .isEqualTo("ARCHIVED");
    assertThat(lessons.get(1).path("concepts").get(1).path("status").asString())
        .isEqualTo("ACTIVE");
  }

  @Test
  void readOnlyMembersCanReadButOtherWorkspacesCannot() throws Exception {
    Account owner = register("TEACHING");
    String subject = createSubject(owner, "Toán");
    createTopic(owner, subject, null, "Chương 1");

    Account other = register("TEACHING");
    HttpResponse<String> hidden =
        send("GET", API + "/subjects/" + subject + "/tree", null, other, null);
    assertProblem(hidden, 404, "CURRICULUM_NOT_FOUND");
    assertThat(hidden.body()).doesNotContain("Chương 1");

    Account student = register("LEARNING");
    addMembership(student.accountId(), owner.workspaceId(), "STUDENT");
    student = login(student);
    HttpResponse<String> readable =
        send("GET", API + "/subjects/" + subject + "/tree", null, student, owner.workspaceId());
    assertThat(readable.statusCode()).isEqualTo(200);
    assertThat(names(data(readable).path("chapters"))).containsExactly("Chương 1");
  }

  private void reorder(Account teacher, String path, String body) throws Exception {
    assertThat(send("PUT", API + path, body, teacher, null).statusCode()).isEqualTo(200);
  }

  private static String ids(String... values) {
    return "[\"" + String.join("\",\"", values) + "\"]";
  }

  private String createConcept(Account teacher, String lesson, String name) throws Exception {
    HttpResponse<String> response =
        send(
            "POST",
            API + "/topics/" + lesson + "/concepts",
            "{\"name\":\"" + name + "\"}",
            teacher,
            null);
    assertThat(response.statusCode()).isEqualTo(201);
    return data(response).path("id").asString();
  }

  private static List<String> names(JsonNode items) {
    return StreamSupport.stream(items.spliterator(), false)
        .map(item -> item.path("name").asString())
        .toList();
  }
}
