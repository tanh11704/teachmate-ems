package com.ems.teachmate.subscription;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.subscription.application.command.*;
import com.ems.teachmate.subscription.application.port.in.*;
import com.ems.teachmate.subscription.application.port.out.PlanStore;
import com.ems.teachmate.subscription.domain.model.*;
import com.ems.teachmate.support.*;
import java.net.URI;
import java.net.http.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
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
class TenantEntitlementApiTests {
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

  private Plan plan(User owner, SubscriberKind kind, int classrooms, int seats) {
    Map<QuotaCode, QuotaLimit> quotas = new EnumMap<>(QuotaCode.class);
    quotas.put(QuotaCode.CLASSROOMS, QuotaLimit.of(classrooms));
    quotas.put(QuotaCode.TEACHER_SEATS, QuotaLimit.of(seats));
    quotas.put(QuotaCode.ACTIVE_STUDENTS, QuotaLimit.of(0));
    return admin.createPlan(
        new CreatePlanCommand(
            new PlanCode("TEST_" + UUID.randomUUID().toString().replace("-", "").toUpperCase()),
            "Gói giới hạn",
            kind == SubscriberKind.PERSONAL ? PlanAudience.TEACHER : PlanAudience.CENTER,
            new PlanTerms(Set.of(), quotas),
            null,
            "Kiểm thử",
            owner.id()));
  }

  private HttpResponse<String> request(User user, String method, String path, String body)
      throws Exception {
    return client.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + path))
            .header("Authorization", "Bearer " + user.token())
            .header("X-Tenant-Id", user.workspace().toString())
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private JsonNode expect(HttpResponse<String> response, int status) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
    return json.readTree(response.body());
  }

  private String classBody() {
    return "{\"name\":\"Lớp kiểm thử\",\"subject\":\"Toán\"}";
  }

  @Test
  void quotasBlockOnlyNewClassesIncludingLegacyAndCloneAndArchiveReleasesCapacity()
      throws Exception {
    User teacher = user("TEACHING");
    UUID original = store.findDefault(SubscriberKind.PERSONAL).orElseThrow().id();
    Plan limited = plan(teacher, SubscriberKind.PERSONAL, 1, 1);
    try {
      store.assignDefault(SubscriberKind.PERSONAL, limited.id(), teacher.id(), Instant.now());
      JsonNode created =
          expect(request(teacher, "POST", "/classrooms", classBody()), 201).path("data");
      String path = "/classrooms/" + created.path("id").asString();
      JsonNode problem = expect(request(teacher, "POST", "/classrooms", classBody()), 409);
      assertThat(problem.path("code").asString()).isEqualTo("PLAN_QUOTA_REACHED");
      assertThat(problem.path("quota").asString()).isEqualTo("CLASSROOMS");
      assertThat(problem.path("limit").asInt()).isEqualTo(1);
      assertThat(problem.path("used").asInt()).isEqualTo(1);
      assertThat(problem.path("detail").asString()).contains("Không gian làm việc", "1/1");
      assertThat(problem.path("correlationId").asString()).isNotBlank();
      expect(request(teacher, "POST", path + "/clone", "{}"), 409);
      expect(request(teacher, "POST", "/classrooms/" + UUID.randomUUID(), classBody()), 409);
      expect(request(teacher, "GET", path, null), 200);
      expect(request(teacher, "PATCH", path, classBody()), 200);
      JsonNode usage = get(teacher, teacher.workspace(), 200).path("data");
      assertThat(Instant.parse(usage.path("measuredAt").asString()))
          .isBeforeOrEqualTo(Instant.now());
      for (JsonNode quota : usage.path("quotas")) {
        if (quota.path("code").asString().equals("ACTIVE_STUDENTS")) {
          assertThat(quota.path("used").isNull()).isTrue();
          assertThat(quota.path("usageStatus").asString()).isEqualTo("UNMEASURED");
        } else {
          assertThat(quota.path("used").asInt()).isEqualTo(1);
          assertThat(quota.path("usageStatus").asString()).isEqualTo("REACHED");
          assertThat(quota.path("measuredAt").asString()).endsWith("Z");
        }
      }
      expect(request(teacher, "POST", path + "/archive", null), 200);
      expect(request(teacher, "POST", "/classrooms", classBody()), 201);
    } finally {
      store.assignDefault(SubscriberKind.PERSONAL, original, teacher.id(), Instant.now());
    }
  }

  @Test
  void concurrentCreationCannotConsumeTheSameLastSlot() throws Exception {
    User teacher = user("TEACHING");
    UUID original = store.findDefault(SubscriberKind.PERSONAL).orElseThrow().id();
    Plan limited = plan(teacher, SubscriberKind.PERSONAL, 1, 1);
    try {
      store.assignDefault(SubscriberKind.PERSONAL, limited.id(), teacher.id(), Instant.now());
      try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
        CountDownLatch start = new CountDownLatch(1);
        Callable<Integer> create =
            () -> {
              start.await();
              return request(teacher, "POST", "/classrooms", classBody()).statusCode();
            };
        Future<Integer> a = executor.submit(create), b = executor.submit(create);
        start.countDown();
        assertThat(List.of(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS)))
            .containsExactlyInAnyOrder(201, 409);
      }
    } finally {
      store.assignDefault(SubscriberKind.PERSONAL, original, teacher.id(), Instant.now());
    }
  }

  @Test
  void zeroQuotaAndMissingFeaturesNeverPaywallEnrolledStudents() throws Exception {
    User teacher = user("TEACHING"), student = user("LEARNING");
    JsonNode classroom =
        expect(request(teacher, "POST", "/classrooms", classBody()), 201).path("data");
    UUID original = store.findDefault(SubscriberKind.PERSONAL).orElseThrow().id();
    Plan zero = plan(teacher, SubscriberKind.PERSONAL, 0, 0);
    try {
      store.assignDefault(SubscriberKind.PERSONAL, zero.id(), teacher.id(), Instant.now());
      expect(
          request(
              student,
              "POST",
              "/classrooms/join",
              "{\"code\":\""
                  + classroom.path("joinCode").asString()
                  + "\",\"classroomId\":\""
                  + classroom.path("id").asString()
                  + "\"}"),
          200);
      JsonNode enrollments =
          expect(request(student, "GET", "/classrooms/my-enrollments", null), 200);
      assertThat(enrollments.toString()).doesNotContain("PLAN_");
    } finally {
      store.assignDefault(SubscriberKind.PERSONAL, original, teacher.id(), Instant.now());
    }
  }

  @Test
  void blueprintWritesAreGatedButExistingBlueprintCanBeRead() throws Exception {
    User teacher = user("TEACHING");
    String path = "/assessments/" + UUID.randomUUID();
    String policy =
        "{\"durationSeconds\":3600,\"maxAttempts\":2,\"feedbackReleaseMode\":\"AFTER_WINDOW_CLOSE\",\"feedbackDetailLevel\":\"SCORE_AND_CORRECTNESS\",\"shuffleQuestions\":true,\"shuffleAnswers\":false,\"opensAt\":\"2026-10-17T01:00:00Z\",\"closesAt\":\"2026-10-17T03:00:00Z\",\"reconnectGraceSeconds\":60}";
    expect(
        request(
            teacher,
            "PUT",
            path,
            "{\"title\":\"Đề kiểm thử\",\"type\":\"QUIZ\",\"expectedVersion\":0,\"policy\":"
                + policy
                + "}"),
        201);
    UUID original = store.findDefault(SubscriberKind.PERSONAL).orElseThrow().id();
    Plan limited = plan(teacher, SubscriberKind.PERSONAL, 0, 0);
    try {
      store.assignDefault(SubscriberKind.PERSONAL, limited.id(), teacher.id(), Instant.now());
      expect(request(teacher, "GET", path + "/blueprint", null), 200);
      String cells =
          "{\"expectedBlueprintVersion\":0,\"pointsPerItem\":1,\"cells\":[{\"conceptId\":\""
              + UUID.randomUUID()
              + "\",\"cognitiveLevel\":\"NHAN_BIET\",\"questionCount\":1}]}";
      for (HttpResponse<String> response :
          List.of(
              request(teacher, "PUT", path + "/blueprint", cells),
              request(
                  teacher,
                  "PUT",
                  path + "/blueprint-generations/" + UUID.randomUUID(),
                  "{\"blueprintVersion\":1,\"expectedItemsVersion\":0}"))) {
        JsonNode problem = expect(response, 403);
        assertThat(problem.path("code").asString()).isEqualTo("PLAN_FEATURE_NOT_INCLUDED");
        assertThat(problem.path("feature").asString()).isEqualTo("ASSESSMENT_BLUEPRINT");
      }
    } finally {
      store.assignDefault(SubscriberKind.PERSONAL, original, teacher.id(), Instant.now());
    }
  }

  @Test
  void importIsRejectedBeforeAnyObjectOrImportIsStored() throws Exception {
    User teacher = user("TEACHING");
    UUID original = store.findDefault(SubscriberKind.PERSONAL).orElseThrow().id();
    Plan limited = plan(teacher, SubscriberKind.PERSONAL, 0, 0);
    try {
      store.assignDefault(SubscriberKind.PERSONAL, limited.id(), teacher.id(), Instant.now());
      String boundary = "tm106Boundary";
      // A valid DOCX, so the rejection proves the plan gate rather than file validation.
      java.io.ByteArrayOutputStream upload = new java.io.ByteArrayOutputStream();
      upload.write(
          ("--"
                  + boundary
                  + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"test.docx\"\r\nContent-Type: application/vnd.openxmlformats-officedocument.wordprocessingml.document\r\n\r\n")
              .getBytes(java.nio.charset.StandardCharsets.UTF_8));
      upload.write(
          com.ems.teachmate.questionbank.DocxQuestionExtractorTests.docx("Câu 1. Bị chặn"));
      upload.write(
          ("\r\n--" + boundary + "--\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
      HttpResponse<String> response =
          client.send(
              HttpRequest.newBuilder(
                      URI.create("http://localhost:" + port + "/api/v1/question-imports"))
                  .header("Authorization", "Bearer " + teacher.token())
                  .header("X-Tenant-Id", teacher.workspace().toString())
                  .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                  .header("Idempotency-Key", UUID.randomUUID().toString())
                  .POST(HttpRequest.BodyPublishers.ofByteArray(upload.toByteArray()))
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      JsonNode problem = expect(response, 403);
      assertThat(problem.path("code").asString()).isEqualTo("PLAN_FEATURE_NOT_INCLUDED");
      assertThat(problem.path("feature").asString()).isEqualTo("QUESTION_IMPORT");
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM questionbank.question_imports WHERE workspace_id=?",
                  Long.class,
                  teacher.workspace()))
          .isZero();
    } finally {
      store.assignDefault(SubscriberKind.PERSONAL, original, teacher.id(), Instant.now());
    }
  }

  @Test
  void acceptingNewStaffIsAuthoritativeButExistingStaffDoesNotConsumeAnotherSeat()
      throws Exception {
    User owner = user("TEACHING"), invited = user("TEACHING");
    UUID org = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces(id,name,type,created_at) VALUES (?,'Quota organization','ORGANIZATION',now())",
        org);
    jdbc.update(
        "INSERT INTO identity.memberships(id,account_id,workspace_id,role,status,created_at) VALUES (?,?,?,'ORG_OWNER','ACTIVE',now())",
        UUID.randomUUID(),
        owner.id(),
        org);
    User scopedOwner = new User(scoped(owner, org, "ORG_OWNER"), owner.id(), org);
    String email =
        jdbc.queryForObject(
            "SELECT email FROM identity.accounts WHERE id=?", String.class, invited.id());
    UUID original = store.findDefault(SubscriberKind.ORGANIZATION).orElseThrow().id();
    Plan limited = plan(owner, SubscriberKind.ORGANIZATION, 1, 1);
    try {
      store.assignDefault(SubscriberKind.ORGANIZATION, limited.id(), owner.id(), Instant.now());
      JsonNode invitation =
          expect(
                  request(
                      scopedOwner,
                      "POST",
                      "/organizations/current/invitations",
                      "{\"email\":\"" + email + "\",\"role\":\"TEACHER\"}"),
                  201)
              .path("data");
      String accept = "{\"secret\":\"" + invitation.path("code").asString() + "\"}";
      JsonNode problem = expect(request(invited, "POST", "/invitations/accept", accept), 409);
      assertThat(problem.path("code").asString()).isEqualTo("PLAN_QUOTA_REACHED");
      assertThat(problem.path("quota").asString()).isEqualTo("TEACHER_SEATS");
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM identity.memberships WHERE account_id=? AND workspace_id=?",
                  Long.class,
                  invited.id(),
                  org))
          .isZero();
      UUID reviewerMembership = UUID.randomUUID();
      jdbc.update(
          "INSERT INTO identity.memberships(id,account_id,workspace_id,role,status,created_at) VALUES (?,?,?,'REVIEWER','ACTIVE',now())",
          reviewerMembership,
          invited.id(),
          org);
      String memberPath = "/organizations/current/members/" + reviewerMembership;
      assertThat(
              expect(
                      request(
                          scopedOwner,
                          "PUT",
                          memberPath + "/role",
                          "{\"role\":\"TEACHER\",\"reason\":\"Kiểm thử quota\"}"),
                      409)
                  .path("code")
                  .asString())
          .isEqualTo("PLAN_QUOTA_REACHED");
      jdbc.update(
          "UPDATE identity.memberships SET role='TEACHER',status='SUSPENDED' WHERE id=?",
          reviewerMembership);
      assertThat(
              expect(
                      request(
                          scopedOwner,
                          "PUT",
                          memberPath + "/status",
                          "{\"status\":\"ACTIVE\",\"reason\":\"Kiểm thử quota\"}"),
                      409)
                  .path("code")
                  .asString())
          .isEqualTo("PLAN_QUOTA_REACHED");
      jdbc.update("DELETE FROM identity.memberships WHERE id=?", reviewerMembership);
      jdbc.update(
          "INSERT INTO identity.memberships(id,account_id,workspace_id,role,status,created_at) VALUES (?,?,?,'ORG_MANAGER','ACTIVE',now())",
          UUID.randomUUID(),
          invited.id(),
          org);
      expect(request(invited, "POST", "/invitations/accept", accept), 200);
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(distinct account_id) FROM identity.memberships WHERE workspace_id=? AND status='ACTIVE'",
                  Long.class,
                  org))
          .isEqualTo(2);
    } finally {
      store.assignDefault(SubscriberKind.ORGANIZATION, original, owner.id(), Instant.now());
    }
  }

  @Test
  void usageReportsNearLimitAtApprovedThreshold() throws Exception {
    User teacher = user("TEACHING");
    UUID original = store.findDefault(SubscriberKind.PERSONAL).orElseThrow().id();
    Plan limited = plan(teacher, SubscriberKind.PERSONAL, 5, 5);
    try {
      store.assignDefault(SubscriberKind.PERSONAL, limited.id(), teacher.id(), Instant.now());
      for (int i = 0; i < 4; i++) expect(request(teacher, "POST", "/classrooms", classBody()), 201);
      JsonNode data = get(teacher, teacher.workspace(), 200).path("data");
      for (JsonNode quota : data.path("quotas")) {
        if (quota.path("code").asString().equals("CLASSROOMS")) {
          assertThat(quota.path("used").asInt()).isEqualTo(4);
          assertThat(quota.path("usageStatus").asString()).isEqualTo("NEAR_LIMIT");
        }
      }
    } finally {
      store.assignDefault(SubscriberKind.PERSONAL, original, teacher.id(), Instant.now());
    }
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
