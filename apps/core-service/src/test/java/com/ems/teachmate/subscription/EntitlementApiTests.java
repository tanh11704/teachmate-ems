package com.ems.teachmate.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.subscription.application.command.CreatePlanCommand;
import com.ems.teachmate.subscription.application.command.SchedulePlanVersionCommand;
import com.ems.teachmate.subscription.application.command.StartSubscriptionCommand;
import com.ems.teachmate.subscription.application.command.StartSubscriptionCommand.Action;
import com.ems.teachmate.subscription.application.command.TransitionSubscriptionCommand;
import com.ems.teachmate.subscription.application.command.TransitionSubscriptionCommand.Type;
import com.ems.teachmate.subscription.application.port.in.EntitlementQueryUseCase;
import com.ems.teachmate.subscription.application.port.in.PlanAdministrationUseCase;
import com.ems.teachmate.subscription.application.port.in.SubscriptionAdministrationUseCase;
import com.ems.teachmate.subscription.application.port.out.PlanStore;
import com.ems.teachmate.subscription.application.port.out.SubscriptionStore;
import com.ems.teachmate.subscription.domain.exception.SubscriptionAccessDeniedException;
import com.ems.teachmate.subscription.domain.model.FeatureCode;
import com.ems.teachmate.subscription.domain.model.Plan;
import com.ems.teachmate.subscription.domain.model.PlanAudience;
import com.ems.teachmate.subscription.domain.model.PlanCode;
import com.ems.teachmate.subscription.domain.model.PlanTerms;
import com.ems.teachmate.subscription.domain.model.QuotaCode;
import com.ems.teachmate.subscription.domain.model.QuotaLimit;
import com.ems.teachmate.subscription.domain.model.SubscriberKind;
import com.ems.teachmate.subscription.domain.model.Subscription;
import com.ems.teachmate.subscription.domain.model.SubscriptionStatus;
import com.ems.teachmate.subscription.domain.model.SubscriptionTerm;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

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
  @Autowired SubscriptionStore subscriptions;
  @Autowired SubscriptionAdministrationUseCase lifecycle;
  @Autowired Clock clock;
  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void teacherSeesFullCatalogAndDefaultChangesButNotScheduledTerms() throws Exception {
    User teacher = user("TEACHING");
    JsonNode initial = get(teacher, teacher.workspace(), 200).path("data");
    assertThat(initial.path("planCode").asString()).isEqualTo("TEACHER_FREE");
    assertThat(initial.path("features").size()).isEqualTo(3);
    assertThat(initial.path("quotas").size()).isEqualTo(3);
    assertThat(initial.path("measuredAt").asString()).endsWith("Z");
    for (JsonNode quota : initial.path("quotas")) {
      if (quota.path("code").asString().equals("ACTIVE_STUDENTS")) {
        assertThat(quota.path("usageStatus").asString()).isEqualTo("UNMEASURED");
        assertThat(quota.path("used").isNull()).isTrue();
      } else {
        assertThat(quota.path("used").asLong()).isGreaterThanOrEqualTo(0);
        assertThat(quota.path("measuredAt").asString()).endsWith("Z");
      }
    }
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
        assertThat(query.current(tenant).entitlement().planCode().value())
            .isEqualTo("CENTER_STANDARD");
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

  @Test
  void subscriptionControlsTermsAndFallsBackImmediatelyWithoutExpiryJob() throws Exception {
    User teacher = user("TEACHING");
    Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    Map<QuotaCode, QuotaLimit> quotas = new EnumMap<>(QuotaCode.class);
    for (QuotaCode code : QuotaCode.values()) {
      quotas.put(code, QuotaLimit.of(2));
    }
    Plan plan =
        Plan.create(
            UUID.randomUUID(),
            new PlanCode("TEST_" + UUID.randomUUID().toString().replace("-", "").toUpperCase()),
            "Gói riêng",
            PlanAudience.TEACHER,
            new PlanTerms(Set.of(FeatureCode.QUESTION_IMPORT), quotas),
            null,
            "Ban đầu",
            teacher.id(),
            now);
    store.insertPlan(plan);
    UUID id =
        lifecycle
            .start(
                new StartSubscriptionCommand(
                    teacher.workspace(), Action.TRIAL, plan.code(), null, "Dùng thử"),
                teacher.id())
            .subscription()
            .id();
    JsonNode data = get(teacher, teacher.workspace(), 200).path("data");
    assertThat(data.path("source").asString()).isEqualTo("SUBSCRIPTION");
    assertThat(data.path("planCode").asString()).isEqualTo(plan.code().value());
    assertThat(data.path("subscription").path("status").asString()).isEqualTo("TRIAL");
    assertThat(data.path("subscription").path("effectiveStatus").asString()).isEqualTo("TRIAL");
    data.path("quotas").forEach(q -> assertThat(q.path("limit").asInt()).isEqualTo(2));
    data.path("features")
        .forEach(
            f ->
                assertThat(f.path("granted").asBoolean())
                    .isEqualTo(f.path("code").asString().equals("QUESTION_IMPORT")));
    quotas.replaceAll((code, limit) -> QuotaLimit.of(3));
    admin.scheduleVersion(
        new SchedulePlanVersionCommand(
            plan.code(),
            1,
            new PlanTerms(Set.of(FeatureCode.QUESTION_IMPORT), quotas),
            null,
            "Đổi điều khoản",
            teacher.id()));
    JsonNode current = get(teacher, teacher.workspace(), 200).path("data");
    assertThat(current.path("version").asInt()).isEqualTo(2);
    current.path("quotas").forEach(q -> assertThat(q.path("limit").asInt()).isEqualTo(3));
    lifecycle.transition(
        new TransitionSubscriptionCommand(
            id, Type.ACTIVATE, 0, "Kích hoạt", now.plusSeconds(172800)),
        teacher.id());
    lifecycle.transition(
        new TransitionSubscriptionCommand(id, Type.PAUSE, 1, "Tạm dừng", null), teacher.id());
    JsonNode paused = get(teacher, teacher.workspace(), 200).path("data");
    assertThat(paused.path("source").asString()).isEqualTo("DEFAULT_PLAN");
    assertThat(paused.path("subscription").path("status").asString()).isEqualTo("PAUSED");
    lifecycle.transition(
        new TransitionSubscriptionCommand(id, Type.CANCEL, 2, "Hủy", null), teacher.id());
    assertThat(get(teacher, teacher.workspace(), 200).path("data").path("subscription").isNull())
        .isTrue();
    Subscription expired =
        Subscription.restore(
            UUID.randomUUID(),
            teacher.workspace(),
            SubscriberKind.PERSONAL,
            plan.id(),
            SubscriptionStatus.ACTIVE,
            new SubscriptionTerm(now.minusSeconds(3600), now.minusSeconds(1)),
            null,
            0);
    subscriptions.insert(expired, teacher.id(), now);
    JsonNode overdue = get(teacher, teacher.workspace(), 200).path("data");
    assertThat(overdue.path("source").asString()).isEqualTo("DEFAULT_PLAN");
    assertThat(overdue.path("subscription").path("status").asString()).isEqualTo("ACTIVE");
    assertThat(overdue.path("subscription").path("effectiveStatus").asString())
        .isEqualTo("EXPIRED");
    assertThat(Instant.parse(overdue.path("subscription").path("termEndsAt").asString()))
        .isEqualTo(expired.term().endsAt());
    assertThat(subscriptions.findById(expired.id()).orElseThrow().status())
        .isEqualTo(SubscriptionStatus.ACTIVE);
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
