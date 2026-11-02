package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

class CurriculumChangeApiTests extends CurriculumApiTestSupport {
  @Test
  void readsRealHistoryNewestFirstWithDefaultsPaginationAndSafeFields() throws Exception {
    Account teacher = register("TEACHING");
    String subject = createSubject(teacher, "Toán");
    String chapter = createTopic(teacher, subject, null, "Chương 1");
    String lesson = createTopic(teacher, subject, chapter, "Bài 1");
    HttpResponse<String> created =
        send(
            "POST",
            API + "/topics/" + lesson + "/concepts",
            "{\"name\":\"Mệnh đề\"}",
            teacher,
            null);
    assertThat(created.statusCode()).isEqualTo(201);
    String concept = data(created).path("id").asString();
    assertThat(
            send("PATCH", API + "/concepts/" + concept, "{\"name\":\"Tên mới\"}", teacher, null)
                .statusCode())
        .isEqualTo(200);
    assertThat(
            send("POST", API + "/concepts/" + concept + "/archive", null, teacher, null)
                .statusCode())
        .isEqualTo(200);
    String path = history(subject);
    HttpResponse<String> response = send("GET", path, null, teacher, null);
    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode all = data(response);
    assertThat(all.path("page").asInt()).isZero();
    assertThat(all.path("size").asInt()).isEqualTo(20);
    assertThat(all.path("totalItems").asLong()).isEqualTo(6);
    assertThat(all.path("totalPages").asInt()).isEqualTo(1);
    assertThat(all.path("hasNext").asBoolean()).isFalse();
    assertThat(all.path("items")).hasSize(6);
    assertThat(all.path("items").get(0).path("action").asString()).isEqualTo("ARCHIVED");
    assertThat(all.path("items").get(1).path("action").asString()).isEqualTo("RENAMED");
    assertThat(all.toString()).doesNotContain("workspaceId", "subjectId", "email");
    String conceptPath = conceptHistory(concept);
    HttpResponse<String> conceptResponse = send("GET", conceptPath, null, teacher, null);
    assertThat(conceptResponse.statusCode()).isEqualTo(200);
    JsonNode conceptLog = data(conceptResponse);
    assertThat(conceptLog.path("totalItems").asLong()).isEqualTo(3);
    assertThat(conceptLog.path("size").asInt()).isEqualTo(20);
    assertThat(conceptLog.path("items"))
        .extracting(item -> item.path("action").asString())
        .containsExactly("ARCHIVED", "RENAMED", "CREATED");
    assertThat(conceptLog.path("items"))
        .allSatisfy(
            item -> {
              assertThat(item.path("nodeId").asString()).isEqualTo(concept);
              assertThat(item.path("actorId").asString()).isEqualTo(teacher.accountId().toString());
            });
    assertThat(conceptLog.toString()).doesNotContain("workspaceId", "subjectId", "email");
    JsonNode middle = data(send("GET", conceptPath + "?page=1&size=1", null, teacher, null));
    assertThat(middle.path("items").get(0)).isEqualTo(conceptLog.path("items").get(1));
    assertThat(middle.path("totalPages").asInt()).isEqualTo(3);
    assertThat(middle.path("hasNext").asBoolean()).isTrue();
    JsonNode beyondLast = data(send("GET", conceptPath + "?page=1&size=100", null, teacher, null));
    assertThat(beyondLast.path("items")).isEmpty();
    assertThat(beyondLast.path("totalItems").asLong()).isEqualTo(3);
    assertThat(beyondLast.path("hasNext").asBoolean()).isFalse();
    JsonNode next = data(send("GET", path + "?page=1&size=2", null, teacher, null));
    assertThat(next.path("items").get(0)).isEqualTo(all.path("items").get(2));
    assertThat(next.path("page").asInt()).isEqualTo(1);
    assertThat(next.path("totalPages").asInt()).isEqualTo(3);
    assertThat(next.path("hasNext").asBoolean()).isTrue();
    assertThat(
            send("POST", API + "/subjects/" + subject + "/archive", null, teacher, null)
                .statusCode())
        .isEqualTo(200);
    assertThat(data(send("GET", path, null, teacher, null)).path("totalItems").asLong())
        .isEqualTo(7);
    assertThat(send("GET", conceptPath, null, teacher, null).statusCode()).isEqualTo(200);
  }

  @Test
  void deletedConceptIsNotFoundWhileItsHistoryRemainsReadableUnderTheSubject() throws Exception {
    Account teacher = register("TEACHING");
    String subject = createSubject(teacher, "Toán");
    String concept = createConcept(teacher, subject);
    assertThat(send("GET", conceptHistory(concept), null, teacher, null).statusCode())
        .isEqualTo(200);
    assertThat(send("DELETE", API + "/concepts/" + concept, null, teacher, null).statusCode())
        .isEqualTo(204);
    assertProblem(
        send("GET", conceptHistory(concept), null, teacher, null), 404, "CURRICULUM_NOT_FOUND");
    JsonNode subjectLog = data(send("GET", history(subject), null, teacher, null));
    assertThat(subjectLog.path("items"))
        .filteredOn(item -> item.path("nodeId").asString().equals(concept))
        .extracting(item -> item.path("action").asString())
        .containsExactly("DELETED", "CREATED");
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void enforcesAuthenticationTenantAndCurrentReadPermission(boolean forConcept) throws Exception {
    Account owner = register("TEACHING");
    String subject = createSubject(owner, "Tên riêng tư");
    String path = forConcept ? conceptHistory(createConcept(owner, subject)) : history(subject);
    Account other = register("TEACHING");
    assertThat(send("GET", path, null, null, null).statusCode()).isEqualTo(401);
    assertProblem(sendWithoutTenant("GET", path, owner), 400, "TENANT_CONTEXT_REQUIRED");
    HttpResponse<String> hidden = send("GET", path, null, other, null);
    assertProblem(hidden, 404, "CURRICULUM_NOT_FOUND");
    assertThat(hidden.body())
        .doesNotContain("Tên riêng tư", "Mệnh đề", owner.workspaceId().toString());
    assertThat(send("GET", path, null, other, owner.workspaceId()).statusCode()).isEqualTo(403);
    String missing =
        forConcept
            ? conceptHistory(UUID.randomUUID().toString())
            : history(UUID.randomUUID().toString());
    assertProblem(send("GET", missing, null, owner, null), 404, "CURRICULUM_NOT_FOUND");
    jdbc.update(
        "INSERT INTO identity.account_permission_overrides(account_id, workspace_id, permission_code, effect) VALUES (?, ?, 'CONTENT_READ', 'DENY')",
        owner.accountId(),
        owner.workspaceId());
    assertThat(send("GET", path, null, owner, null).statusCode()).isEqualTo(403);
    jdbc.update(
        "DELETE FROM identity.account_permission_overrides WHERE account_id = ? AND workspace_id = ?",
        owner.accountId(),
        owner.workspaceId());
    jdbc.update(
        "UPDATE identity.memberships SET status = 'SUSPENDED' WHERE account_id = ? AND workspace_id = ?",
        owner.accountId(),
        owner.workspaceId());
    assertThat(send("GET", path, null, owner, null).statusCode()).isEqualTo(403);
  }

  @ParameterizedTest
  @CsvSource({
    "false,page=-1,422,/page", "true,page=-1,422,/page",
    "false,size=0,422,/size", "true,size=0,422,/size",
    "false,size=101,422,/size", "true,size=101,422,/size",
    "false,page=abc,400,", "true,page=abc,400,",
    "false,size=abc,400,", "true,size=abc,400,"
  })
  void rejectsInvalidPagination(boolean forConcept, String query, int status, String field)
      throws Exception {
    Account teacher = register("TEACHING");
    String subject = createSubject(teacher, "Toán");
    String path = forConcept ? conceptHistory(createConcept(teacher, subject)) : history(subject);
    HttpResponse<String> response = send("GET", path + "?" + query, null, teacher, null);
    assertThat(response.statusCode()).isEqualTo(status);
    if (field != null) {
      assertProblem(response, 422, "CURRICULUM_PAGE_INVALID");
      assertThat(json.readTree(response.body()).path("errors").get(0).path("field").asString())
          .isEqualTo(field);
    }
  }

  private String history(String subject) {
    return API + "/subjects/" + subject + "/changes";
  }

  private String conceptHistory(String concept) {
    return API + "/concepts/" + concept + "/changes";
  }

  private String createConcept(Account teacher, String subject) throws Exception {
    String chapter = createTopic(teacher, subject, null, "Chương 1");
    String lesson = createTopic(teacher, subject, chapter, "Bài 1");
    HttpResponse<String> created =
        send(
            "POST",
            API + "/topics/" + lesson + "/concepts",
            "{\"name\":\"Mệnh đề\"}",
            teacher,
            null);
    assertThat(created.statusCode()).isEqualTo(201);
    return data(created).path("id").asString();
  }
}
