package com.ems.teachmate.subscription;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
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
class SubscriptionAdminApiTests {
  @Value("${local.server.port}")
  int port;

  @Autowired ObjectMapper json;
  @Autowired RecordingAccountMailer mail;
  @Autowired JwtEncoder encoder;
  @Autowired JdbcTemplate jdbc;
  @Autowired Clock clock;
  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void lifecycleInvoicesAndSummaryHistoryMatchContract() throws Exception {
    String token = token(true);
    String path = "/workspaces/" + workspace("PERSONAL") + "/subscriptions";
    JsonNode trial = call("POST", path, start("TRIAL", "TEACHER_FREE"), token, 201);
    assertThat(trial.path("status").asString()).isEqualTo("TRIAL");
    assertThat(trial.path("invoices").size()).isZero();
    String subscription = "/subscriptions/" + trial.path("id").asString();
    JsonNode detail = call("GET", subscription, null, token, 200);
    assertThat(detail).isEqualTo(trial);
    JsonNode listed = call("GET", path, null, token, 200);
    assertThat(listed.path("open")).isEqualTo(trial);
    Map<String, Object> activate = move("ACTIVATE", 0);
    activate.put("termEndsAt", clock.instant().plusSeconds(86400).toString());
    JsonNode active = call("POST", subscription + "/transitions", activate, token, 200);
    assertThat(active.path("status").asString()).isEqualTo("ACTIVE");
    JsonNode first = active.path("invoices").get(0);
    assertThat(first.path("status").asString()).isEqualTo("PENDING");
    assertThat(first.path("period").path("startsAt")).isEqualTo(active.path("termStartsAt"));
    assertThat(first.path("period").path("endsAt")).isEqualTo(active.path("termEndsAt"));
    String invoice = subscription + "/invoices/" + first.path("id").asString();
    Map<String, Object> payment =
        Map.of(
            "paymentReference", "TM108-TEST", "amountVnd", 120000, "note", "Thu tiền thử nghiệm");
    JsonNode paid = call("POST", invoice + "/payment", payment, token, 200);
    assertThat(paid.path("invoices").get(0).path("status").asString()).isEqualTo("PAID");
    assertThat(paid.path("changes").get(0).path("reason").asString())
        .isEqualTo("Thu tiền thử nghiệm");
    failure(invoice + "/payment", payment, token, 409, "INVOICE_TRANSITION_INVALID", null);
    failure(
        invoice + "/void",
        Map.of("reason", "Không hủy hóa đơn đã trả"),
        token,
        409,
        "INVOICE_TRANSITION_INVALID",
        null);
    Map<String, Object> renew = move("RENEW", 1);
    renew.put("termEndsAt", clock.instant().plusSeconds(172800).toString());
    JsonNode renewed = call("POST", subscription + "/transitions", renew, token, 200);
    assertThat(renewed.path("termStartsAt")).isEqualTo(active.path("termEndsAt"));
    JsonNode pending = renewed.path("invoices").get(0);
    assertThat(pending.path("status").asString()).isEqualTo("PENDING");
    Map<String, Object> reason = Map.of("reason", "Hủy hóa đơn thử nghiệm");
    JsonNode voided =
        call(
            "POST",
            subscription + "/invoices/" + pending.path("id").asString() + "/void",
            reason,
            token,
            200);
    assertThat(voided.path("invoices").get(0).path("note").asString())
        .isEqualTo(reason.get("reason"));
    assertThat(voided.path("invoices").get(0).path("status").asString()).isEqualTo("VOID");
    int revision = 2;
    for (String type : List.of("PAUSE", "RESUME", "CANCEL")) {
      JsonNode moved =
          call("POST", subscription + "/transitions", move(type, revision++), token, 200);
      assertThat(moved.path("status").asString())
          .isEqualTo(
              type.equals("PAUSE") ? "PAUSED" : type.equals("RESUME") ? "ACTIVE" : "CANCELLED");
    }
    JsonNode history = call("GET", path, null, token, 200);
    assertThat(history.path("open").isNull()).isTrue();
    JsonNode summary = history.path("history").get(0);
    assertThat(summary.size()).isEqualTo(10);
    assertThat(summary.has("invoices") || summary.has("changes")).isFalse();
    assertThat(summary.path("status").asString()).isEqualTo("CANCELLED");
    assertThat(call("GET", subscription, null, token, 200).path("changes").size()).isEqualTo(8);
  }

  @Test
  void enforcesPermissionMembershipOfInvoicesAndConflictCodes() throws Exception {
    String token = token(true);
    String path = "/workspaces/" + workspace("PERSONAL") + "/subscriptions";
    Map<String, Object> request = start("ACTIVATE", "TEACHER_FREE");
    request.put("termEndsAt", clock.instant().plusSeconds(86400).toString());
    JsonNode active = call("POST", path, request, token, 201);
    String subscription = "/subscriptions/" + active.path("id").asString();
    String invoice =
        subscription + "/invoices/" + active.path("invoices").get(0).path("id").asString();
    String denied = token(false);
    for (String target : List.of(path, subscription)) call("GET", target, null, denied, 403);
    call("POST", path, request, denied, 403);
    call("POST", subscription + "/transitions", move("PAUSE", 0), denied, 403);
    call("POST", invoice + "/payment", Map.of("paymentReference", "TEST"), denied, 403);
    call("POST", invoice + "/void", Map.of("reason", "Hủy"), denied, 403);
    failure(path, request, token, 409, "SUBSCRIPTION_ALREADY_OPEN", null);
    failure(
        subscription + "/transitions",
        move("RESUME", 0),
        token,
        409,
        "SUBSCRIPTION_TRANSITION_INVALID",
        null);
    call("POST", subscription + "/transitions", move("PAUSE", 0), token, 200);
    failure(
        subscription + "/transitions",
        move("RESUME", 0),
        token,
        409,
        "SUBSCRIPTION_REVISION_CONFLICT",
        null);
    error(
        call("GET", "/subscriptions/" + UUID.randomUUID(), null, token, 404),
        "SUBSCRIPTION_NOT_FOUND",
        null);
    String other =
        call("POST", "/workspaces/" + workspace("PERSONAL") + "/subscriptions", request, token, 201)
            .path("id")
            .asString();
    for (String id :
        List.of(
            UUID.randomUUID().toString(), active.path("invoices").get(0).path("id").asString())) {
      for (String action : List.of("payment", "void")) {
        Object body =
            action.equals("payment") ? Map.of("paymentReference", "TEST") : Map.of("reason", "Hủy");
        failure(
            "/subscriptions/" + other + "/invoices/" + id + "/" + action,
            body,
            token,
            404,
            "INVOICE_NOT_FOUND",
            null);
      }
    }
  }

  @Test
  void validatesFieldsTermsAudienceWorkspaceAndMalformedBodies() throws Exception {
    String token = token(true);
    String path = "/workspaces/" + workspace("PERSONAL") + "/subscriptions";
    for (String malformed :
        List.of("{", "{\"action\":\"UNKNOWN\"}", "{\"termEndsAt\":\"bad-date\"}"))
      failure(path, malformed, token, 400, "INVALID_REQUEST", null);
    for (String field : List.of("action", "planCode", "reason")) {
      Map<String, Object> invalid = start("TRIAL", "TEACHER_FREE");
      invalid.remove(field);
      failure(path, invalid, token, 422, "VALIDATION_ERROR", "/" + field);
    }
    Map<String, Object> blank = start("TRIAL", "TEACHER_FREE");
    blank.put("reason", " ");
    failure(path, blank, token, 422, "VALIDATION_ERROR", "/reason");
    for (String action : List.of("TRIAL", "ACTIVATE")) {
      Map<String, Object> invalid = start(action, "TEACHER_FREE");
      invalid.put(
          "termEndsAt",
          clock.instant().plusSeconds((action.equals("TRIAL") ? 91L : 1200L) * 86400).toString());
      failure(path, invalid, token, 422, "SUBSCRIPTION_TERM_INVALID", "/termEndsAt");
    }
    failure(
        path, start("TRIAL", "CENTER_STANDARD"), token, 422, "PLAN_AUDIENCE_MISMATCH", "/planCode");
    failure(path, start("TRIAL", "TEST_MISSING"), token, 404, "PLAN_NOT_FOUND", null);
    failure(
        "/workspaces/" + workspace("ACCOUNT") + "/subscriptions",
        start("TRIAL", "TEACHER_FREE"),
        token,
        422,
        "SUBSCRIPTION_NOT_APPLICABLE",
        null);
    Map<String, Object> valid = start("ACTIVATE", "TEACHER_FREE");
    valid.put("termEndsAt", clock.instant().plusSeconds(86400).toString());
    JsonNode active = call("POST", path, valid, token, 201);
    String subscription = "/subscriptions/" + active.path("id").asString();
    failure(
        subscription + "/transitions",
        Map.of("type", "PAUSE", "reason", "Tạm dừng"),
        token,
        422,
        "VALIDATION_ERROR",
        "/expectedRevision");
    String invoice =
        subscription + "/invoices/" + active.path("invoices").get(0).path("id").asString();
    for (String field : List.of("paymentReference", "amountVnd", "note")) {
      Map<String, Object> invalid = new HashMap<>(Map.of("paymentReference", "TEST"));
      invalid.put(
          field, field.equals("amountVnd") ? -1 : field.equals("note") ? "x".repeat(501) : " ");
      failure(invoice + "/payment", invalid, token, 422, "VALIDATION_ERROR", "/" + field);
    }
    failure(invoice + "/void", Map.of("reason", " "), token, 422, "VALIDATION_ERROR", "/reason");
  }

  private Map<String, Object> start(String action, String plan) {
    return new HashMap<>(Map.of("action", action, "planCode", plan, "reason", "Kiểm thử đăng ký"));
  }

  private Map<String, Object> move(String type, int revision) {
    return new HashMap<>(
        Map.of("type", type, "expectedRevision", revision, "reason", "Kiểm thử chuyển trạng thái"));
  }

  private String workspace(String type) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces (id, name, type) VALUES (?, 'Kiểm thử API L7', ?)",
        id,
        type);
    return id.toString();
  }

  private void failure(
      String path, Object body, String token, int status, String code, String pointer)
      throws Exception {
    error(call("POST", path, body, token, status), code, pointer);
  }

  private void error(JsonNode response, String code, String pointer) {
    assertThat(response.path("code").asString()).isEqualTo(code);
    assertThat(response.path("correlationId").asString()).isNotBlank();
    if (pointer != null)
      assertThat(response.path("errors").get(0).path("field").asString()).isEqualTo(pointer);
  }

  private JsonNode call(String method, String path, Object body, String token, int status)
      throws Exception {
    HttpResponse<String> response =
        client.send(
            HttpRequest.newBuilder(
                    URI.create("http://localhost:" + port + "/api/v1/subscription" + path))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .method(
                    method,
                    body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(
                            body instanceof String text ? text : json.writeValueAsString(body)))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
    JsonNode parsed = json.readTree(response.body());
    return status < 400 ? parsed.path("data") : parsed;
  }

  private String token(boolean admin) throws Exception {
    String issued =
        json.readTree(
                TestAccounts.registerVerified(
                        client,
                        port,
                        mail,
                        "subscription-" + UUID.randomUUID() + "@example.test",
                        "long-test-password-123",
                        "LEARNING")
                    .body())
            .path("data")
            .path("accessToken")
            .asString();
    JsonNode claims = json.readTree(Base64.getUrlDecoder().decode(issued.split("\\.")[1]));
    Instant now = clock.instant();
    JwtClaimsSet signed =
        JwtClaimsSet.builder()
            .issuer("teachmate")
            .subject(claims.path("sub").asString())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(600))
            .claim("sid", claims.path("sid").asString())
            .claim("roles", List.of(admin ? "SYSTEM_ADMIN" : "TEACHER"))
            .claim("permissions", admin ? List.of("SYSTEM_MANAGE") : List.of())
            .build();
    return encoder
        .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), signed))
        .getTokenValue();
  }
}
