package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ConceptPrerequisiteApiTests extends CurriculumApiTestSupport {
  private Account teacher;
  private String a;
  private String b;

  @BeforeEach
  void tree() throws Exception {
    teacher = register("TEACHING");
    String subject = createSubject(teacher, "Toán");
    String chapter = createTopic(teacher, subject, null, "Chương");
    String lesson = createTopic(teacher, subject, chapter, "Bài");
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
    assertProblem(add(teacher, other), 422, "CURRICULUM_PREREQUISITE_OTHER_SUBJECT");
    send("POST", API + "/concepts/" + a + "/archive", null, teacher, null);
    assertProblem(add(teacher, a), 409, "CURRICULUM_PREREQUISITE_CONCEPT_ARCHIVED");
    assertThat(send("DELETE", path() + "/" + a, null, teacher, null).statusCode()).isEqualTo(204);
  }
}
