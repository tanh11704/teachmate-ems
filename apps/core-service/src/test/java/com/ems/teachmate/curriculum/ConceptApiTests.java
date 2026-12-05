package com.ems.teachmate.curriculum;

import static java.time.temporal.ChronoUnit.MICROS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.ems.teachmate.curriculum.application.port.out.CurriculumChangeStore;
import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import com.ems.teachmate.curriculum.domain.model.CurriculumChangeAction;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ConceptApiTests extends CurriculumApiTestSupport {
  @Autowired CurriculumChangeStore changes;

  @Test
  void teacherManagesConceptsOfALesson() throws Exception {
    Account teacher = register("TEACHING");
    String subject = createSubject(teacher, "Toán");
    String chapter = createTopic(teacher, subject, null, "Chương 1");
    String lesson = createTopic(teacher, subject, chapter, "Bài 1");
    String otherLesson = createTopic(teacher, subject, chapter, "Bài 2");

    HttpResponse<String> created = postConcept(teacher, lesson, "Mệnh đề", "Câu khẳng định");
    assertThat(created.statusCode()).isEqualTo(201);
    assertThat(data(created).path("lessonId").asString()).isEqualTo(lesson);
    assertThat(data(created).path("status").asString()).isEqualTo("ACTIVE");
    String first = data(created).path("id").asString();
    String second = createConcept(teacher, lesson, "Phủ định");

    HttpResponse<String> reordered =
        send(
            "PUT",
            API + "/topics/" + lesson + "/concepts/order",
            "{\"conceptIds\":[\"" + second + "\",\"" + first + "\"]}",
            teacher,
            null);
    assertThat(reordered.statusCode()).isEqualTo(200);
    assertThat(conceptNames(lesson)).containsExactly("Phủ định", "Mệnh đề");

    HttpResponse<String> updated =
        send(
            "PATCH",
            API + "/concepts/" + first,
            "{\"name\":\"Mệnh đề toán học\",\"description\":\"\",\"lessonId\":\""
                + otherLesson
                + "\"}",
            teacher,
            null);
    assertThat(updated.statusCode()).isEqualTo(200);
    assertThat(data(updated).path("description").isNull()).isTrue();
    assertThat(data(updated).path("status").asString()).isEqualTo("ACTIVE");
    assertThat(conceptNames(otherLesson)).containsExactly("Mệnh đề toán học");

    assertThat(send("DELETE", API + "/concepts/" + second, null, teacher, null).statusCode())
        .isEqualTo(204);
    assertThat(conceptNames(lesson)).isEmpty();
    List<CurriculumChange> edits = history(teacher, first);
    assertThat(edits)
        .extracting(CurriculumChange::action)
        .containsExactlyInAnyOrder(
            CurriculumChangeAction.CREATED, CurriculumChangeAction.RENAMED,
            CurriculumChangeAction.DESCRIPTION_CHANGED, CurriculumChangeAction.MOVED);
    assertThat(edits)
        .filteredOn(change -> change.action() != CurriculumChangeAction.CREATED)
        .extracting(CurriculumChange::occurredAt)
        .containsOnly(edits.getFirst().occurredAt());
    assertThat(edits)
        .filteredOn(change -> change.action() == CurriculumChangeAction.MOVED)
        .singleElement()
        .satisfies(
            change -> {
              assertThat(change.parentBefore()).isEqualTo(UUID.fromString(lesson));
              assertThat(change.parentAfter()).isEqualTo(UUID.fromString(otherLesson));
              assertThat(change.parentNameBefore()).isEqualTo("Bài 1");
              assertThat(change.parentNameAfter()).isEqualTo("Bài 2");
            });
    assertThat(history(teacher, second))
        .extracting(CurriculumChange::action)
        .containsExactlyInAnyOrder(CurriculumChangeAction.CREATED, CurriculumChangeAction.DELETED);
    assertThat(history(teacher, lesson))
        .filteredOn(change -> change.action() == CurriculumChangeAction.REORDERED)
        .hasSize(1);
  }

  @Test
  void teacherArchivesAndRestoresConceptsAndArchivedConceptsRejectUpdates() throws Exception {
    Account teacher = register("TEACHING");
    String subject = createSubject(teacher, "Toán");
    String chapter = createTopic(teacher, subject, null, "Chương 1");
    String lesson = createTopic(teacher, subject, chapter, "Bài 1");
    String concept = createConcept(teacher, lesson, "Mệnh đề");

    HttpResponse<String> archived = conceptAction(teacher, concept, "archive");
    assertThat(archived.statusCode()).isEqualTo(200);
    assertThat(data(archived).path("status").asString()).isEqualTo("ARCHIVED");
    HttpResponse<String> archivedAgain = conceptAction(teacher, concept, "archive");
    assertThat(archivedAgain.statusCode()).isEqualTo(200);
    assertThat(data(archivedAgain).path("status").asString()).isEqualTo("ARCHIVED");
    // The first response carries the clock instant; PostgreSQL stores it at microsecond precision.
    assertThat(Instant.parse(data(archivedAgain).path("updatedAt").asString()))
        .isCloseTo(Instant.parse(data(archived).path("updatedAt").asString()), within(1, MICROS));

    for (String body :
        List.of("{}", "{\"lessonId\":\"" + lesson + "\"}", "{\"name\":\"Tên mới\"}")) {
      assertProblem(
          send("PATCH", API + "/concepts/" + concept, body, teacher, null),
          409,
          "CURRICULUM_CONCEPT_ARCHIVED");
    }

    HttpResponse<String> restored = conceptAction(teacher, concept, "restore");
    assertThat(restored.statusCode()).isEqualTo(200);
    assertThat(data(restored).path("status").asString()).isEqualTo("ACTIVE");
    HttpResponse<String> edited = send("PATCH", API + "/concepts/" + concept, "{}", teacher, null);
    assertThat(edited.statusCode()).isEqualTo(200);
    assertThat(data(edited).path("status").asString()).isEqualTo("ACTIVE");

    assertThat(conceptAction(teacher, concept, "archive").statusCode()).isEqualTo(200);
    createConcept(teacher, lesson, "MỆNH ĐỀ");
    assertProblem(conceptAction(teacher, concept, "restore"), 422, "CURRICULUM_NAME_DUPLICATE");
    assertThat(conceptNames(lesson)).containsExactly("Mệnh đề", "MỆNH ĐỀ");
    assertThat(history(teacher, concept))
        .extracting(CurriculumChange::action)
        .containsExactlyInAnyOrder(
            CurriculumChangeAction.CREATED,
            CurriculumChangeAction.ARCHIVED,
            CurriculumChangeAction.RESTORED,
            CurriculumChangeAction.ARCHIVED);
  }

  @Test
  void rejectsInvalidPlacementDuplicatesAndDeletingUsedData() throws Exception {
    Account teacher = register("TEACHING");
    String subject = createSubject(teacher, "Toán");
    String chapter = createTopic(teacher, subject, null, "Chương 1");
    String lesson = createTopic(teacher, subject, chapter, "Bài 1");
    String concept = createConcept(teacher, lesson, "Mệnh đề");

    assertProblem(postConcept(teacher, chapter, "Tập hợp", null), 422, "CURRICULUM_INVALID_PARENT");
    assertProblem(
        send(
            "PUT",
            API + "/topics/" + chapter + "/concepts/order",
            "{\"conceptIds\":[]}",
            teacher,
            null),
        422,
        "CURRICULUM_INVALID_PARENT");
    assertProblem(postConcept(teacher, lesson, "MỆNH ĐỀ", null), 422, "CURRICULUM_NAME_DUPLICATE");
    assertProblem(
        send(
            "PUT",
            API + "/topics/" + lesson + "/concepts/order",
            "{\"conceptIds\":[]}",
            teacher,
            null),
        422,
        "CURRICULUM_ORDER_INVALID");
    assertProblem(
        send("DELETE", API + "/topics/" + lesson, null, teacher, null),
        409,
        "CURRICULUM_HAS_CHILDREN");

    // Stands in for question mappings (TM-45), which will reference concepts the same way.
    String table = "curriculum.test_concept_refs_" + UUID.randomUUID().toString().replace("-", "");
    jdbc.execute("CREATE TABLE " + table + " (concept_id UUID REFERENCES curriculum.concepts(id))");
    try {
      jdbc.update("INSERT INTO " + table + " VALUES (?)", UUID.fromString(concept));
      List<CurriculumChange> beforeDelete = history(teacher, concept);
      assertProblem(
          send("DELETE", API + "/concepts/" + concept, null, teacher, null),
          409,
          "CURRICULUM_CONCEPT_IN_USE");
      assertThat(conceptNames(lesson)).containsExactly("Mệnh đề");
      assertThat(history(teacher, concept)).containsExactlyElementsOf(beforeDelete);
    } finally {
      jdbc.execute("DROP TABLE " + table);
    }
  }

  @Test
  void protectsOtherWorkspacesArchivedSubjectsAndReadOnlyRoles() throws Exception {
    Account owner = register("TEACHING");
    String subject = createSubject(owner, "Toán");
    String chapter = createTopic(owner, subject, null, "Chương 1");
    String lesson = createTopic(owner, subject, chapter, "Bài 1");
    String concept = createConcept(owner, lesson, "Mệnh đề");

    Account other = register("TEACHING");
    HttpResponse<String> foreignEdit =
        send("PATCH", API + "/concepts/" + concept, "{\"name\":\"Đổi tên\"}", other, null);
    assertProblem(foreignEdit, 404, "CURRICULUM_NOT_FOUND");
    assertThat(foreignEdit.body()).doesNotContain("Mệnh đề");
    assertProblem(postConcept(other, lesson, "Tập hợp", null), 404, "CURRICULUM_NOT_FOUND");

    Account student = register("LEARNING");
    assertThat(postConcept(student, lesson, "Tập hợp", null).statusCode()).isEqualTo(403);
    for (String action : List.of("archive", "restore")) {
      assertThat(conceptAction(student, concept, action).statusCode()).isEqualTo(403);
      assertProblem(conceptAction(other, concept, action), 404, "CURRICULUM_NOT_FOUND");
      assertProblem(
          sendWithoutTenant("POST", API + "/concepts/" + concept + "/" + action, owner),
          400,
          "TENANT_CONTEXT_REQUIRED");
    }

    send("POST", API + "/subjects/" + subject + "/archive", null, owner, null);
    assertProblem(postConcept(owner, lesson, "Tập hợp", null), 409, "CURRICULUM_SUBJECT_ARCHIVED");
    assertThat(conceptNames(lesson)).containsExactly("Mệnh đề");
    for (String action : List.of("archive", "restore")) {
      assertProblem(conceptAction(owner, concept, action), 409, "CURRICULUM_SUBJECT_ARCHIVED");
    }
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM curriculum.concepts WHERE id = ?",
                String.class,
                UUID.fromString(concept)))
        .isEqualTo("ACTIVE");
  }

  private HttpResponse<String> conceptAction(Account account, String concept, String action)
      throws Exception {
    return send("POST", API + "/concepts/" + concept + "/" + action, null, account, null);
  }

  private String createConcept(Account teacher, String lesson, String name) throws Exception {
    HttpResponse<String> response = postConcept(teacher, lesson, name, null);
    assertThat(response.statusCode()).isEqualTo(201);
    return data(response).path("id").asString();
  }

  private HttpResponse<String> postConcept(
      Account teacher, String lesson, String name, String description) throws Exception {
    String text = description == null ? "null" : "\"" + description + "\"";
    return send(
        "POST",
        API + "/topics/" + lesson + "/concepts",
        "{\"name\":\"" + name + "\",\"description\":" + text + "}",
        teacher,
        null);
  }

  private List<String> conceptNames(String lesson) {
    return jdbc.queryForList(
        "SELECT name FROM curriculum.concepts WHERE topic_id = ? ORDER BY sort_order, id",
        String.class,
        UUID.fromString(lesson));
  }

  private List<CurriculumChange> history(Account teacher, String node) {
    TenantContext tenant =
        new TenantContext(teacher.workspaceId(), teacher.accountId(), "concept-api-history-test");
    return changes.findByNode(tenant, UUID.fromString(node), 0, 20).items();
  }
}
