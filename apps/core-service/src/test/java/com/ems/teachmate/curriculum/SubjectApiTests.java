package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class SubjectApiTests extends CurriculumApiTestSupport {
  private static final String SUBJECTS = API + "/subjects";
  private static final String MATH_10 =
      "{\"name\":\"Toán\",\"gradeLevel\":\"Lớp 10\",\"framework\":\"GDPT 2018\"}";

  @Test
  void restoresSubjectAndRejectsDuplicateOrAlreadyActiveState() throws Exception {
    Account teacher = register("TEACHING");
    String id =
        json.readTree(send("POST", SUBJECTS, MATH_10, teacher, null).body())
            .path("data")
            .path("id")
            .asString();
    String path = SUBJECTS + "/" + id;
    assertProblem(
        send("POST", path + "/restore", null, teacher, null), 409, "CURRICULUM_SUBJECT_ACTIVE");
    assertThat(send("POST", path + "/archive", null, teacher, null).statusCode()).isEqualTo(200);
    String otherId =
        json.readTree(
                send(
                        "POST",
                        SUBJECTS,
                        "{\"name\":\"TOÁN\",\"gradeLevel\":\"lớp 10\",\"framework\":\"gdpt 2018\"}",
                        teacher,
                        null)
                    .body())
            .path("data")
            .path("id")
            .asString();
    HttpResponse<String> duplicate = send("POST", path + "/restore", null, teacher, null);
    assertProblem(duplicate, 422, "CURRICULUM_NAME_DUPLICATE");
    assertThat(json.readTree(duplicate.body()).path("errors").get(0).path("field").asString())
        .isEqualTo("/name");
    assertThat(
            json.readTree(send("GET", path, null, teacher, null).body())
                .path("data")
                .path("status")
                .asString())
        .isEqualTo("ARCHIVED");
    assertThat(
            send("POST", SUBJECTS + "/" + otherId + "/archive", null, teacher, null).statusCode())
        .isEqualTo(200);
    HttpResponse<String> restored = send("POST", path + "/restore", null, teacher, null);
    assertThat(restored.statusCode()).isEqualTo(200);
    JsonNode data = json.readTree(restored.body()).path("data");
    assertThat(data.path("id").asString()).isEqualTo(id);
    assertThat(data.path("status").asString()).isEqualTo("ACTIVE");
    assertThat(send("PATCH", path, MATH_10, teacher, null).statusCode()).isEqualTo(200);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM curriculum.change_log WHERE node_id = ?::uuid AND action = 'RESTORED'",
                Integer.class,
                id))
        .isEqualTo(1);
  }

  @Test
  void teacherManagesSubjectsAndFindsThemBySubject() throws Exception {
    Account teacher = register("TEACHING");

    HttpResponse<String> created = send("POST", SUBJECTS, MATH_10, teacher, teacher.workspaceId());
    assertThat(created.statusCode()).isEqualTo(201);
    JsonNode subject = json.readTree(created.body()).path("data");
    String subjectId = subject.path("id").asString();
    assertThat(subject.path("workspaceId").asString()).isEqualTo(teacher.workspaceId().toString());
    assertThat(subject.path("status").asString()).isEqualTo("ACTIVE");
    send("POST", SUBJECTS, "{\"name\":\"Vật lí\",\"gradeLevel\":\"Lớp 11\"}", teacher, null);

    JsonNode found =
        json.readTree(send("GET", SUBJECTS + "?q=to%C3%A1n", null, teacher, null).body());
    assertThat(found.path("data")).hasSize(1);
    assertThat(found.path("data").get(0).path("id").asString()).isEqualTo(subjectId);

    HttpResponse<String> updated =
        send(
            "PATCH",
            SUBJECTS + "/" + subjectId,
            "{\"name\":\"Đại số\",\"gradeLevel\":\"Lớp 10\"}",
            teacher,
            null);
    assertThat(updated.statusCode()).isEqualTo(200);
    assertThat(json.readTree(updated.body()).path("data").path("framework").isNull()).isTrue();

    HttpResponse<String> archived =
        send("POST", SUBJECTS + "/" + subjectId + "/archive", null, teacher, null);
    assertThat(json.readTree(archived.body()).path("data").path("status").asString())
        .isEqualTo("ARCHIVED");
    assertThat(
            json.readTree(send("GET", SUBJECTS + "?status=ACTIVE", null, teacher, null).body())
                .path("data"))
        .hasSize(1);
    assertProblem(
        send("PATCH", SUBJECTS + "/" + subjectId, MATH_10, teacher, null),
        409,
        "CURRICULUM_SUBJECT_ARCHIVED");
  }

  @Test
  void rejectsInvalidAndDuplicateSubjectsWithFieldDetails() throws Exception {
    Account teacher = register("TEACHING");

    HttpResponse<String> blank =
        send("POST", SUBJECTS, "{\"name\":\" \",\"gradeLevel\":\"Lớp 10\"}", teacher, null);
    assertProblem(blank, 422, "CURRICULUM_NAME_INVALID");
    assertThat(json.readTree(blank.body()).path("errors").get(0).path("field").asString())
        .isEqualTo("/name");

    assertThat(send("POST", SUBJECTS, MATH_10, teacher, null).statusCode()).isEqualTo(201);
    HttpResponse<String> duplicate =
        send(
            "POST",
            SUBJECTS,
            "{\"name\":\"TOÁN\",\"gradeLevel\":\"lớp 10\",\"framework\":\"gdpt 2018\"}",
            teacher,
            null);
    assertProblem(duplicate, 422, "CURRICULUM_NAME_DUPLICATE");
  }

  @Test
  void subjectsAreIsolatedPerWorkspace() throws Exception {
    Account owner = register("TEACHING");
    Account other = register("TEACHING");
    String subjectId =
        json.readTree(send("POST", SUBJECTS, MATH_10, owner, null).body())
            .path("data")
            .path("id")
            .asString();

    HttpResponse<String> hidden = send("GET", SUBJECTS + "/" + subjectId, null, other, null);
    assertProblem(hidden, 404, "CURRICULUM_NOT_FOUND");
    assertThat(hidden.body()).doesNotContain("Toán");
    assertProblem(
        send("POST", SUBJECTS + "/" + subjectId + "/restore", null, other, null),
        404,
        "CURRICULUM_NOT_FOUND");
    assertProblem(
        send("POST", SUBJECTS + "/" + subjectId + "/archive", null, other, null),
        404,
        "CURRICULUM_NOT_FOUND");
    assertThat(json.readTree(send("GET", SUBJECTS, null, other, null).body()).path("data"))
        .isEmpty();
    assertThat(send("GET", SUBJECTS, null, other, owner.workspaceId()).statusCode()).isEqualTo(403);
  }

  @Test
  void studentCanReadButNotManageAndSuspendedTeacherIsRejected() throws Exception {
    Account student = register("LEARNING");
    assertThat(send("GET", SUBJECTS, null, student, null).statusCode()).isEqualTo(200);
    assertThat(send("POST", SUBJECTS, MATH_10, student, null).statusCode()).isEqualTo(403);

    assertThat(
            send(
                    "POST",
                    SUBJECTS + "/" + java.util.UUID.randomUUID() + "/restore",
                    null,
                    student,
                    null)
                .statusCode())
        .isEqualTo(403);
    Account owner = register("TEACHING");
    Account coTeacher = register("TEACHING");
    addMembership(coTeacher.accountId(), owner.workspaceId(), "TEACHER");
    coTeacher = login(coTeacher);
    assertThat(send("POST", SUBJECTS, MATH_10, coTeacher, owner.workspaceId()).statusCode())
        .isEqualTo(201);

    jdbc.update(
        "UPDATE identity.memberships SET status = 'SUSPENDED' WHERE account_id = ? AND workspace_id = ?",
        coTeacher.accountId(),
        owner.workspaceId());
    assertThat(
            send(
                    "POST",
                    SUBJECTS + "/" + java.util.UUID.randomUUID() + "/restore",
                    null,
                    coTeacher,
                    owner.workspaceId())
                .statusCode())
        .isEqualTo(403);
    assertThat(send("GET", SUBJECTS, null, coTeacher, owner.workspaceId()).statusCode())
        .isEqualTo(403);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM curriculum.subjects WHERE workspace_id = ?",
                Integer.class,
                owner.workspaceId()))
        .isEqualTo(1);
  }
}
