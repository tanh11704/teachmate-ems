package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.curriculum.application.port.out.CurriculumChangeStore;
import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import com.ems.teachmate.curriculum.domain.model.CurriculumChangeAction;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class TopicApiTests extends CurriculumApiTestSupport {
  @Autowired CurriculumChangeStore changes;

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
    assertThat(history(teacher, subject))
        .hasSize(7)
        .filteredOn(change -> change.nodeId().equals(UUID.fromString(lessonId)))
        .extracting(CurriculumChange::action)
        .containsExactlyInAnyOrder(
            CurriculumChangeAction.CREATED,
            CurriculumChangeAction.RENAMED,
            CurriculumChangeAction.MOVED);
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
        send(
            "PUT",
            API + "/subjects/" + subject + "/topics/order",
            "{\"parentId\":\"" + lesson + "\",\"topicIds\":[]}",
            teacher,
            null),
        422,
        "CURRICULUM_INVALID_PARENT");
    List<CurriculumChange> beforeDelete = history(teacher, subject);
    assertThat(beforeDelete).hasSize(3);
    assertProblem(
        send("DELETE", API + "/topics/" + chapter, null, teacher, null),
        409,
        "CURRICULUM_HAS_CHILDREN");
    assertThat(history(teacher, subject)).containsExactlyElementsOf(beforeDelete);

    assertThat(send("DELETE", API + "/topics/" + lesson, null, teacher, null).statusCode())
        .isEqualTo(204);
    assertThat(send("DELETE", API + "/topics/" + chapter, null, teacher, null).statusCode())
        .isEqualTo(204);
    assertThat(chapterNames(subject)).isEmpty();
    assertThat(history(teacher, subject))
        .hasSize(5)
        .filteredOn(change -> change.action() == CurriculumChangeAction.DELETED)
        .extracting(CurriculumChange::nodeId)
        .containsExactlyInAnyOrder(UUID.fromString(lesson), UUID.fromString(chapter));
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

  private List<String> chapterNames(String subject) {
    return jdbc.queryForList(
        """
        SELECT name FROM curriculum.topics
        WHERE subject_id = ? AND parent_id IS NULL ORDER BY sort_order, id
        """,
        String.class,
        UUID.fromString(subject));
  }

  private List<CurriculumChange> history(Account teacher, String subject) {
    TenantContext tenant =
        new TenantContext(teacher.workspaceId(), teacher.accountId(), "topic-api-history-test");
    return changes.findBySubject(tenant, UUID.fromString(subject), 0, 20).items();
  }
}
