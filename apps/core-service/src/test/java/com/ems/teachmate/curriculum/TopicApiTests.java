package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TopicApiTests extends CurriculumApiTestSupport {
  @Test
  void teacherBuildsReordersAndMovesChaptersAndLessons() throws Exception {
    Account teacher = register("TEACHING");
    String subject = createSubject(teacher, "Toán");
    String first = createTopic(teacher, subject, null, "Chương 1");
    String second = createTopic(teacher, subject, null, "Chương 2");

    HttpResponse<String> lesson = postTopic(teacher, subject, first, "Bài 1");
    assertThat(lesson.statusCode()).isEqualTo(201);
    assertThat(data(lesson).path("kind").asString()).isEqualTo("LESSON");
    assertThat(data(lesson).path("parentId").asString()).isEqualTo(first);
    String lessonId = data(lesson).path("id").asString();

    HttpResponse<String> reordered =
        send(
            "PUT",
            API + "/subjects/" + subject + "/topics/order",
            "{\"parentId\":null,\"topicIds\":[\"" + second + "\",\"" + first + "\"]}",
            teacher,
            null);
    assertThat(reordered.statusCode()).isEqualTo(200);
    assertThat(chapterNames(subject)).containsExactly("Chương 2", "Chương 1");

    HttpResponse<String> moved =
        send(
            "PATCH",
            API + "/topics/" + lessonId,
            "{\"name\":\"Bài 1. Mệnh đề\",\"parentId\":\"" + second + "\"}",
            teacher,
            null);
    assertThat(moved.statusCode()).isEqualTo(200);
    assertThat(data(moved).path("parentId").asString()).isEqualTo(second);
    assertThat(data(moved).path("name").asString()).isEqualTo("Bài 1. Mệnh đề");
  }

  @Test
  void rejectsChangesThatWouldBreakTheHierarchy() throws Exception {
    Account teacher = register("TEACHING");
    String subject = createSubject(teacher, "Toán");
    String chapter = createTopic(teacher, subject, null, "Chương 1");
    String lesson = createTopic(teacher, subject, chapter, "Bài 1");

    assertProblem(postTopic(teacher, subject, lesson, "Bài con"), 422, "CURRICULUM_INVALID_PARENT");
    assertProblem(postTopic(teacher, subject, null, "CHƯƠNG 1"), 422, "CURRICULUM_NAME_DUPLICATE");
    assertProblem(
        send(
            "PUT",
            API + "/subjects/" + subject + "/topics/order",
            "{\"parentId\":null,\"topicIds\":[]}",
            teacher,
            null),
        422,
        "CURRICULUM_ORDER_INVALID");
    assertProblem(
        send("DELETE", API + "/topics/" + chapter, null, teacher, null),
        409,
        "CURRICULUM_HAS_CHILDREN");

    assertThat(send("DELETE", API + "/topics/" + lesson, null, teacher, null).statusCode())
        .isEqualTo(204);
    assertThat(send("DELETE", API + "/topics/" + chapter, null, teacher, null).statusCode())
        .isEqualTo(204);
    assertThat(chapterNames(subject)).isEmpty();
  }

  @Test
  void protectsOtherWorkspacesArchivedSubjectsAndReadOnlyRoles() throws Exception {
    Account owner = register("TEACHING");
    String subject = createSubject(owner, "Toán");
    String chapter = createTopic(owner, subject, null, "Chương 1");

    Account other = register("TEACHING");
    HttpResponse<String> foreignEdit =
        send("PATCH", API + "/topics/" + chapter, "{\"name\":\"Đổi tên\"}", other, null);
    assertProblem(foreignEdit, 404, "CURRICULUM_NOT_FOUND");
    assertThat(foreignEdit.body()).doesNotContain("Chương 1");
    assertProblem(postTopic(other, subject, null, "Chương 2"), 404, "CURRICULUM_NOT_FOUND");

    Account student = register("LEARNING");
    assertThat(postTopic(student, subject, null, "Chương 2").statusCode()).isEqualTo(403);

    send("POST", API + "/subjects/" + subject + "/archive", null, owner, null);
    assertProblem(postTopic(owner, subject, null, "Chương 2"), 409, "CURRICULUM_SUBJECT_ARCHIVED");
    assertThat(chapterNames(subject)).containsExactly("Chương 1");
  }

  private String createSubject(Account teacher, String name) throws Exception {
    HttpResponse<String> response =
        send(
            "POST",
            API + "/subjects",
            "{\"name\":\"" + name + "\",\"gradeLevel\":\"Lớp 10\"}",
            teacher,
            null);
    assertThat(response.statusCode()).isEqualTo(201);
    return data(response).path("id").asString();
  }

  private String createTopic(Account teacher, String subject, String parentId, String name)
      throws Exception {
    HttpResponse<String> response = postTopic(teacher, subject, parentId, name);
    assertThat(response.statusCode()).isEqualTo(201);
    return data(response).path("id").asString();
  }

  private HttpResponse<String> postTopic(
      Account teacher, String subject, String parentId, String name) throws Exception {
    String parent = parentId == null ? "null" : "\"" + parentId + "\"";
    return send(
        "POST",
        API + "/subjects/" + subject + "/topics",
        "{\"parentId\":" + parent + ",\"name\":\"" + name + "\"}",
        teacher,
        null);
  }

  private List<String> chapterNames(String subject) {
    return jdbc.queryForList(
        """
        SELECT name FROM curriculum.topics
        WHERE subject_id = ? AND parent_id IS NULL ORDER BY sort_order, id
        """,
        String.class,
        UUID.fromString(subject));
  }
}
