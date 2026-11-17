package com.ems.teachmate.subscription;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.subscription.application.command.*;
import com.ems.teachmate.subscription.application.port.in.*;
import com.ems.teachmate.subscription.application.port.out.PlanStore;
import com.ems.teachmate.subscription.domain.exception.SubscriptionAccessDeniedException;
import com.ems.teachmate.subscription.domain.model.*;
import com.ems.teachmate.support.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.net.URI;
import java.net.http.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.*;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EntitlementApiTests {
  @Value("${local.server.port}")
  int port;

  @Autowired ObjectMapper json;
  @Autowired RecordingAccountMailer mail;
  @Autowired JwtEncoder encoder;
  @Autowired JdbcTemplate jdbc;
  @Autowired PlanStore store;
  @Autowired PlanAdministrationUseCase admin;
  @Autowired EntitlementQueryUseCase query;
  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void teacherSeesFullCatalogAndDefaultChangesButNotScheduledTerms() throws Exception {
    User teacher = user("TEACHING");
    JsonNode initial = get(teacher, teacher.workspace(), 200).path("data");
    assertThat(initial.path("planCode").asString()).isEqualTo("TEACHER_FREE");
    assertThat(initial.path("features").size()).isEqualTo(3);
    assertThat(initial.path("quotas").size()).isEqualTo(3);
    Map<QuotaCode, QuotaLimit> quotas = new EnumMap<>(QuotaCode.class);
    for (QuotaCode code : QuotaCode.values()) quotas.put(code, QuotaLimit.of(1));
    Plan plan =
        admin.createPlan(
            new CreatePlanCommand(
                new PlanCode("TEST_" + UUID.randomUUID().toString().replace("-", "").toUpperCase()),
                "Gói kiểm thử",
                PlanAudience.TEACHER,
                new PlanTerms(Set.of(), quotas),
                null,
                "Kiểm thử",
                teacher.id()));
    admin.scheduleVersion(
        new SchedulePlanVersionCommand(
            plan.code(),
            1,
            new PlanTerms(Set.of(FeatureCode.QUESTION_IMPORT), quotas),
            Instant.now().plusSeconds(3600),
            "Hẹn trước",
            teacher.id()));
    UUID original = store.findDefault(SubscriberKind.PERSONAL).orElseThrow().id();
    try {
      store.assignDefault(SubscriberKind.PERSONAL, plan.id(), teacher.id(), Instant.now());
      JsonNode updated = get(teacher, teacher.workspace(), 200).path("data");
      assertThat(updated.path("planCode").asString()).isEqualTo(plan.code().value());
      assertThat(updated.path("version").asInt()).isEqualTo(1);
      assertThat(updated.path("source").asString()).isEqualTo("DEFAULT_PLAN");
      assertThat(updated.path("features").size()).isEqualTo(3);
      updated.path("features").forEach(f -> assertThat(f.path("granted").asBoolean()).isFalse());
    } finally {
      store.assignDefault(SubscriberKind.PERSONAL, original, teacher.id(), Instant.now());
    }
  }

  @Test
  void organizationRolesSeeUnlimitedCenterPlan() throws Exception {
    User teacher = user("TEACHING");
    UUID org = UUID.randomUUID();
    UUID membership = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces (id, name, type, created_at) VALUES (?, 'Kiểm thử', 'ORGANIZATION', now())",
        org);
    jdbc.update(
        "INSERT INTO identity.memberships (id, account_id, workspace_id, role, status, created_at) VALUES (?, ?, ?, 'ORG_OWNER', 'ACTIVE', now())",
        membership,
        teacher.id(),
        org);
    for (String role : List.of("ORG_OWNER", "ORG_MANAGER", "TEACHER")) {
      jdbc.update("UPDATE identity.memberships SET role=? WHERE id=?", role, membership);
      User scoped = new User(scoped(teacher, org, role), teacher.id(), org);
      JsonNode data = get(scoped, org, 200).path("data");
      assertThat(data.path("planCode").asString()).isEqualTo("CENTER_STANDARD");
      assertThat(data.path("quotas").size()).isEqualTo(3);
      data.path("quotas")
          .forEach(
              q -> {
                assertThat(q.path("unlimited").asBoolean()).isTrue();
                assertThat(q.path("limit").isNull()).isTrue();
              });
    }
  }

  @Test
  void rejectsLearnersForeignWorkspaceAndSuspendedMembershipDespiteOldToken() throws Exception {
    for (String intent : List.of("LEARNING", "PARENTING")) {
      User learner = user(intent);
      get(learner, learner.workspace(), 403);
    }
    User teacher = user("TEACHING");
    UUID foreign = UUID.randomUUID();
    assertThat(get(teacher, foreign, 403).toString()).doesNotContain(foreign.toString());
    jdbc.update(
        "UPDATE identity.memberships SET status='SUSPENDED' WHERE account_id=? AND workspace_id=?",
        teacher.id(),
        teacher.workspace());
    get(teacher, teacher.workspace(), 403);
    assertThatThrownBy(
            () ->
                query.current(new TenantContext(teacher.workspace(), teacher.id(), "direct-query")))
        .isInstanceOf(SubscriptionAccessDeniedException.class);
  }

  @ParameterizedTest
  @CsvSource({"REVIEWER, GRANT, 200", "TEACHER, DENY, 403"})
  void honorsCurrentOverridesThroughHttpAndApplication(String role, String effect, int status)
      throws Exception {
    User teacher = user("TEACHING");
    UUID org = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces (id, name, type, created_at) VALUES (?, 'Kiểm thử override', 'ORGANIZATION', now())",
        org);
    jdbc.update(
        "INSERT INTO identity.memberships (id, account_id, workspace_id, role, status, created_at) VALUES (?, ?, ?, ?, 'ACTIVE', now())",
        UUID.randomUUID(),
        teacher.id(),
        org,
        role);
    User scoped = new User(scoped(teacher, org, role), teacher.id(), org);
    int baseline = role.equals("TEACHER") ? 200 : 403;
    get(scoped, org, baseline);
    try {
      jdbc.update(
          "INSERT INTO identity.account_permission_overrides (account_id, workspace_id, permission_code, effect) VALUES (?, ?, 'SUBSCRIPTION_READ', ?)",
          teacher.id(),
          org,
          effect);
      JsonNode response = get(scoped, org, status);
      TenantContext tenant = new TenantContext(org, teacher.id(), "override-query");
      if (status == 200) {
        assertThat(response.path("data").path("planCode").asString()).isEqualTo("CENTER_STANDARD");
        assertThat(query.current(tenant).planCode().value()).isEqualTo("CENTER_STANDARD");
      } else {
        assertThatThrownBy(() -> query.current(tenant))
            .isInstanceOf(SubscriptionAccessDeniedException.class);
      }
    } finally {
      jdbc.update(
          "DELETE FROM identity.account_permission_overrides WHERE account_id=? AND workspace_id=? AND permission_code='SUBSCRIPTION_READ'",
          teacher.id(),
          org);
    }
    get(scoped, org, baseline);
  }

  private JsonNode get(User user, UUID workspace, int status) throws Exception {
    HttpResponse<String> response =
        client.send(
            HttpRequest.newBuilder(
                    URI.create("http://localhost:" + port + "/api/v1/subscription/entitlement"))
                .header("Authorization", "Bearer " + user.token())
                .header("X-Tenant-Id", workspace.toString())
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
    return json.readTree(response.body());
  }

  private User user(String intent) throws Exception {
    JsonNode data =
        json.readTree(
                TestAccounts.registerVerified(
                        client,
                        port,
                        mail,
                        "entitlement-" + UUID.randomUUID() + "@example.test",
                        "long-test-password-123",
                        intent)
                    .body())
            .path("data");
    return new User(
        data.path("accessToken").asString(),
        UUID.fromString(data.path("user").path("id").asString()),
        UUID.fromString(
            data.path("user").path("memberships").get(0).path("workspaceId").asString()));
  }

  private String scoped(User user, UUID workspace, String role) {
    JsonNode claims = json.readTree(Base64.getUrlDecoder().decode(user.token().split("\\.")[1]));
    JwtClaimsSet signed =
        JwtClaimsSet.builder()
            .issuer("teachmate")
            .subject(user.id().toString())
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(120))
            .claim("sid", claims.path("sid").asString())
            .claim("memberships", List.of(workspace.toString()))
            .claim("roles", List.of(role))
            .claim("permissions", List.of("SUBSCRIPTION_READ"))
            .build();
    return encoder
        .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), signed))
        .getTokenValue();
  }

  private record User(String token, UUID id, UUID workspace) {}
}
