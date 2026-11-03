package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.curriculum.application.port.in.ConceptUseCase;
import com.ems.teachmate.curriculum.application.port.in.TaxonomyPublishingUseCase;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.model.PlatformWorkspace;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
@TestPropertySource(properties = "spring.application.name=taxonomy-publishing-test")
class TaxonomyPublishingApiTests extends CurriculumApiTestSupport {
  private static final String CHANGES = API + "/platform/draft/changes";
  @Autowired TaxonomyPublishingUseCase publishing;
  @Autowired ConceptUseCase concepts;
  @Autowired PlatformTransactionManager transactionManager;

  @Test
  void requiresPlatformPublisherAndPreviewsDraftIncludingHiddenConcepts() throws Exception {
    Account teacher = register("TEACHING");
    assertThat(send("GET", CHANGES, null, teacher, null).statusCode()).isEqualTo(403);
    jdbc.update(
        "INSERT INTO identity.account_permission_overrides (account_id, workspace_id, permission_code, effect) VALUES (?, ?, 'CONTENT_PUBLISH', 'GRANT')",
        teacher.accountId(),
        teacher.workspaceId());
    teacher = login(teacher);
    assertThat(send("GET", CHANGES, null, teacher, null).statusCode()).isEqualTo(403);
    TenantContext foreign = new TenantContext(teacher.workspaceId(), teacher.accountId(), "test");
    assertThatThrownBy(() -> publishing.changes(foreign))
        .isInstanceOf(CurriculumAccessDeniedException.class);
    addMembership(teacher.accountId(), PlatformWorkspace.ID, "SYSTEM_ADMIN");
    Account admin = login(teacher);
    assertThat(send("GET", CHANGES, null, admin, PlatformWorkspace.ID).statusCode()).isEqualTo(200);
    assertThat(
            data(send("GET", CHANGES, null, admin, PlatformWorkspace.ID))
                .path("baseVersion")
                .asInt())
        .isZero();
    Account platform =
        new Account(
            admin.accountId(),
            admin.email(),
            admin.password(),
            admin.accessToken(),
            PlatformWorkspace.ID);
    assertProblem(
        publish(platform, "{\"note\":\"Empty\",\"expectedVersion\":0}"),
        409,
        "CURRICULUM_TAXONOMY_NO_CHANGES");
    String subject = createSubject(platform, "Platform subject");
    String chapter = createTopic(platform, subject, null, "Chapter");
    String lesson = createTopic(platform, subject, chapter, "Lesson");
    JsonNode concept =
        data(
            send(
                "POST",
                API + "/topics/" + lesson + "/concepts",
                "{\"name\":\"Hidden\"}",
                platform,
                null));
    assertThat(
            send(
                    "POST",
                    API + "/concepts/" + concept.path("id").asString() + "/archive",
                    null,
                    platform,
                    null)
                .statusCode())
        .isEqualTo(200);
    String archived = createSubject(platform, "Archived subject");
    assertThat(
            send("POST", API + "/subjects/" + archived + "/archive", null, platform, null)
                .statusCode())
        .isEqualTo(200);
    JsonNode preview = data(send("GET", CHANGES, null, platform, null));
    assertThat(preview.path("items").size()).isEqualTo(4);
    assertThat(preview.toString())
        .contains("Hidden", "Chapter", "Lesson")
        .doesNotContain("Archived subject");
    UUID release = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO curriculum.taxonomy_releases VALUES (?, 1, 'Test snapshot', ?, now())",
        release,
        admin.accountId());
    jdbc.update(
        "INSERT INTO curriculum.taxonomy_release_nodes SELECT ?, id, 'SUBJECT', id, NULL, name, NULL, grade_level, framework, status, 0 FROM curriculum.subjects WHERE workspace_id = ? AND status = 'ACTIVE'",
        release,
        PlatformWorkspace.ID);
    jdbc.update(
        "INSERT INTO curriculum.taxonomy_release_nodes SELECT ?, id, kind, subject_id, parent_id, name, NULL, NULL, NULL, 'ACTIVE', sort_order FROM curriculum.topics WHERE workspace_id = ?",
        release,
        PlatformWorkspace.ID);
    jdbc.update(
        "INSERT INTO curriculum.taxonomy_release_nodes SELECT ?, id, 'CONCEPT', subject_id, topic_id, name, description, NULL, NULL, status, sort_order FROM curriculum.concepts WHERE workspace_id = ?",
        release,
        PlatformWorkspace.ID);
    assertThat(data(send("GET", CHANGES, null, platform, null)).path("items").isEmpty()).isTrue();
    assertThat(data(send("GET", CHANGES, null, platform, null)).path("baseVersion").asInt())
        .isEqualTo(1);
    jdbc.update(
        "INSERT INTO identity.account_permission_overrides (account_id, workspace_id, permission_code, effect) VALUES (?, ?, 'CONTENT_PUBLISH', 'DENY')",
        admin.accountId(),
        PlatformWorkspace.ID);
    assertThat(send("GET", CHANGES, null, platform, null).statusCode()).isEqualTo(403);
    TenantContext denied = new TenantContext(PlatformWorkspace.ID, admin.accountId(), "test");
    assertThatThrownBy(() -> publishing.changes(denied))
        .isInstanceOf(CurriculumAccessDeniedException.class);
  }

  private HttpResponse<String> publish(Account account, String body) throws Exception {
    return HttpClient.newHttpClient()
        .send(
            HttpRequest.newBuilder(
                    URI.create("http://localhost:" + port + API + "/platform/releases"))
                .header("Authorization", "Bearer " + account.accessToken())
                .header("X-Tenant-Id", account.workspaceId().toString())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build(),
            HttpResponse.BodyHandlers.ofString());
  }

  @Test
  void publishingLifecycle() throws Exception {
    Account account = register("TEACHING");
    addMembership(account.accountId(), PlatformWorkspace.ID, "SYSTEM_ADMIN");
    Account session = login(account);
    Account admin =
        new Account(
            session.accountId(),
            session.email(),
            session.password(),
            session.accessToken(),
            PlatformWorkspace.ID);
    String subject = createSubject(admin, "Published");
    String chapter = createTopic(admin, subject, null, "Chapter");
    String lesson = createTopic(admin, subject, chapter, "Lesson");
    UUID concept =
        UUID.fromString(
            data(send(
                    "POST",
                    API + "/topics/" + lesson + "/concepts",
                    "{\"name\":\"Hidden\"}",
                    admin,
                    null))
                .path("id")
                .asString());
    concepts.archive(new TenantContext(admin.workspaceId(), admin.accountId(), "test"), concept);
    assertThat(publish(admin, "{\"note\":\"First\",\"expectedVersion\":0}").statusCode())
        .isEqualTo(201);
    String path = API + "/platform/releases";
    Account outsider = register("TEACHING");
    assertThat(publish(outsider, "{}").statusCode()).isEqualTo(403);
    jdbc.update(
        "INSERT INTO identity.account_permission_overrides (account_id, workspace_id, permission_code, effect) VALUES (?, ?, 'CONTENT_PUBLISH', 'GRANT')",
        outsider.accountId(),
        outsider.workspaceId());
    outsider = login(outsider);
    assertThat(publish(outsider, "{}").statusCode()).isEqualTo(403);
    assertThat(send("GET", path, null, outsider, null).statusCode()).isEqualTo(403);
    for (String invalid : List.of("", ",\"expectedVersion\":null", ",\"expectedVersion\":-1")) {
      HttpResponse<String> response = publish(admin, "{\"note\":\"Test\"" + invalid + "}");
      assertProblem(response, 422, "CURRICULUM_TAXONOMY_EXPECTED_VERSION_INVALID");
      assertThat(response.body()).contains("/expectedVersion");
    }
    HttpResponse<String> longNote =
        publish(admin, "{\"note\":\"" + "x".repeat(501) + "\",\"expectedVersion\":1}");
    assertProblem(longNote, 422, "CURRICULUM_TAXONOMY_NOTE_INVALID");
    assertThat(longNote.body()).contains("/note");
    assertProblem(
        publish(admin, "{\"note\":\" \",\"expectedVersion\":1}"),
        422,
        "CURRICULUM_TAXONOMY_NOTE_INVALID");
    assertProblem(
        publish(admin, "{\"note\":\"No changes\",\"expectedVersion\":1}"),
        409,
        "CURRICULUM_TAXONOMY_NO_CHANGES");
    assertProblem(send("GET", path + "?size=0", null, admin, null), 422, "CURRICULUM_PAGE_INVALID");
    String update = "{\"name\":\"Updated\",\"gradeLevel\":\"10\"}";
    assertThat(send("PATCH", API + "/subjects/" + subject, update, admin, null).statusCode())
        .isEqualTo(200);
    assertThat(publish(admin, "{\"note\":\" \",\"expectedVersion\":1}").body()).contains("/note");
    String body = "{\"note\":\" Release two \",\"expectedVersion\":1}";
    String treePath = API + "/platform/subjects/" + subject + "/tree";
    assertThat(
            data(send("GET", treePath, null, outsider, null))
                .path("subject")
                .path("name")
                .asString())
        .isEqualTo("Published");
    assertThat(publish(admin, body).statusCode()).isEqualTo(201);
    JsonNode tree = data(send("GET", treePath, null, outsider, null));
    assertThat(tree.path("subject").path("name").asString()).isEqualTo("Updated");
    assertThat(tree.toString()).doesNotContain("Hidden");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM curriculum.taxonomy_release_nodes WHERE node_id = ? AND status = 'ARCHIVED'",
                Integer.class,
                concept))
        .isEqualTo(2);
    assertProblem(publish(admin, body), 409, "CURRICULUM_TAXONOMY_RELEASE_STALE");
    JsonNode history = data(send("GET", path + "?size=1", null, admin, null));
    assertThat(history.path("totalItems").asInt()).isEqualTo(2);
    assertThat(history.path("items").get(0).path("note").asString()).isEqualTo("Release two");
    assertThat(history.path("hasNext").asBoolean()).isTrue();
    jdbc.update(
        "UPDATE curriculum.subjects SET name = 'Concurrent draft' WHERE id = ?",
        UUID.fromString(subject));
    TenantContext tenant = new TenantContext(admin.workspaceId(), admin.accountId(), "concurrency");
    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      Future<?>[] results = new Future<?>[2];
      new TransactionTemplate(transactionManager)
          .executeWithoutResult(
              status -> {
                jdbc.queryForObject(
                    "SELECT id FROM curriculum.subjects WHERE id = ? FOR UPDATE",
                    UUID.class,
                    UUID.fromString(subject));
                CountDownLatch started = new CountDownLatch(2);
                results[0] =
                    pool.submit(
                        () -> {
                          started.countDown();
                          return publishing.publish(tenant, "Concurrent", 2);
                        });
                results[1] =
                    pool.submit(
                        () -> {
                          started.countDown();
                          return concepts.restore(tenant, concept);
                        });
                try {
                  assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
                  assertThatThrownBy(() -> results[0].get(200, TimeUnit.MILLISECONDS))
                      .isInstanceOf(TimeoutException.class);
                  assertThatThrownBy(() -> results[1].get(200, TimeUnit.MILLISECONDS))
                      .isInstanceOf(TimeoutException.class);
                } catch (InterruptedException e) {
                  throw new IllegalStateException(e);
                }
              });
      results[0].get(20, TimeUnit.SECONDS);
      results[1].get(20, TimeUnit.SECONDS);
      concepts.archive(tenant, concept);
      jdbc.update(
          "UPDATE curriculum.subjects SET name = 'Race draft' WHERE id = ?",
          UUID.fromString(subject));
      Future<HttpResponse<String>> first =
          pool.submit(() -> publish(admin, "{\"note\":\"Race\",\"expectedVersion\":3}"));
      Future<HttpResponse<String>> second =
          pool.submit(() -> publish(admin, "{\"note\":\"Race\",\"expectedVersion\":3}"));
      assertThat(
              List.of(
                  first.get(20, TimeUnit.SECONDS).statusCode(),
                  second.get(20, TimeUnit.SECONDS).statusCode()))
          .containsExactlyInAnyOrder(201, 409);
    }
  }
}
