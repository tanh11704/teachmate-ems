package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.curriculum.application.port.in.TaxonomyPublishingUseCase;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.model.PlatformWorkspace;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

@TestPropertySource(properties = "spring.application.name=taxonomy-publishing-test")
class TaxonomyPublishingApiTests extends CurriculumApiTestSupport {
  private static final String CHANGES = API + "/platform/draft/changes";
  @Autowired TaxonomyPublishingUseCase publishing;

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
}
