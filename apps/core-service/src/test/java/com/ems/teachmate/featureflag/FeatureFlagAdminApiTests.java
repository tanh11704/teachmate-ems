package com.ems.teachmate.featureflag;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.support.*;
import java.net.URI;
import java.net.http.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.*;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class FeatureFlagAdminApiTests {
  @Value("${local.server.port}")
  int port;

  @Autowired ObjectMapper json;
  @Autowired RecordingAccountMailer mail;
  @Autowired JwtEncoder encoder;
  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void createToggleTenantConflictAndAudit() throws Exception {
    TestSession admin = session("SYSTEM_ADMIN");
    String token = admin.token(), key = code();
    JsonNode created = call("POST", "", body(key), token, 201).path("data");
    assertThat(created.path("rules").size()).isZero();
    assertThat(created.path("revision").asInt()).isEqualTo(1);
    assertThat(call("POST", "", body(key), token, 409).path("code").asString())
        .isEqualTo("FEATURE_FLAG_KEY_TAKEN");
    call("PUT", "/" + key + "/rules", rule(1, null, "ON"), token, 200);
    JsonNode evaluation = call("GET", "/" + key + "/evaluation", null, token, 200).path("data");
    assertThat(evaluation.path("enabled").asBoolean()).isTrue();
    assertThat(evaluation.path("source").asString()).isEqualTo("ENVIRONMENT_RULE");
    UUID tenant = admin.workspaceId();
    UUID otherTenant = session("TEACHER").workspaceId();
    assertThat(otherTenant).isNotEqualTo(tenant);
    call("PUT", "/" + key + "/rules", rule(2, tenant, "OFF"), token, 200);
    JsonNode override =
        call("GET", "/" + key + "/evaluation?tenantId=" + tenant, null, token, 200).path("data");
    assertThat(override.path("enabled").asBoolean()).isFalse();
    assertThat(override.path("source").asString()).isEqualTo("TENANT_RULE");
    assertThat(
            call("GET", "/" + key + "/evaluation?tenantId=" + otherTenant, null, token, 200)
                .path("data")
                .path("enabled")
                .asBoolean())
        .isTrue();
    assertThat(
            call("PUT", "/" + key + "/rules", rule(1, null, "OFF"), token, 409)
                .path("code")
                .asString())
        .isEqualTo("FEATURE_FLAG_CONFLICT");
    assertThat(
            call("PUT", "/" + key + "/rules", rule(3, UUID.randomUUID(), "ON"), token, 422)
                .path("code")
                .asString())
        .isEqualTo("FEATURE_FLAG_TENANT_NOT_FOUND");
    call("PUT", "/" + key + "/rules", rule(3, tenant, "INHERIT"), token, 200);
    String path = "/changes?flagKey=" + key + "&limit=2";
    JsonNode first = call("GET", path, null, token, 200).path("data"),
        second =
            call("GET", path + "&cursor=" + first.path("nextCursor").asString(), null, token, 200)
                .path("data");
    assertThat(first.path("hasMore").asBoolean()).isTrue();
    assertThat(second.path("hasMore").asBoolean()).isFalse();
    Set<String> ids = new HashSet<>();
    for (JsonNode page : List.of(first, second))
      for (JsonNode item : page.path("items")) {
        assertThat(ids.add(item.path("id").asString())).isTrue();
        assertThat(item.path("reason").asString()).isNotBlank();
        assertThat(item.path("actorAccountId").asString())
            .isEqualTo(created.path("createdBy").asString());
      }
    assertThat(ids).hasSize(4);
    call("GET", "", null, token, 200);
    JsonNode detail = call("GET", "/" + key, null, token, 200).path("data");
    assertThat(detail.path("revision").asInt()).isEqualTo(4);
    assertThat(detail.path("rules").size()).isEqualTo(1);
    assertThat(detail.path("rules").get(0).path("enabled").asBoolean()).isTrue();
    call("PUT", "/" + key + "/rules", rule(4, null, "OFF"), token, 200);
    JsonNode disabled = call("GET", "/" + key + "/evaluation", null, token, 200).path("data");
    assertThat(disabled.path("enabled").asBoolean()).isFalse();
    assertThat(disabled.path("source").asString()).isEqualTo("ENVIRONMENT_RULE");
    assertThat(call("GET", "/" + key, null, token, 200).path("data").path("revision").asInt())
        .isEqualTo(5);
  }

  @Test
  void validationAndAllEndpointPermissions() throws Exception {
    String admin = token("SYSTEM_ADMIN"), key = code();
    call("POST", "", body(key), admin, 201);
    for (String role : List.of("TEACHER", "ORG_OWNER")) {
      String denied = token(role);
      call("GET", "", null, denied, 403);
      call("POST", "", body(code()), denied, 403);
      call("GET", "/" + key, null, denied, 403);
      call("PUT", "/" + key + "/rules", rule(1, null, "ON"), denied, 403);
      call("GET", "/changes", null, denied, 403);
      call("GET", "/" + key + "/evaluation", null, denied, 403);
    }
    for (String q : List.of("limit=0", "limit=101", "cursor=bad"))
      call("GET", "/changes?" + q, null, admin, 422);
    call("GET", "/" + code(), null, admin, 404);
    assertThat(
            call("GET", "/" + code() + "/evaluation", null, admin, 200)
                .path("data")
                .path("source")
                .asString())
        .isEqualTo("FAIL_SAFE");
    for (String reason : List.of("", " ")) {
      Map<String, Object> b = new HashMap<>(body(code()));
      b.put("reason", reason);
      call("POST", "", b, admin, 422);
      Map<String, Object> r = new HashMap<>(rule(1, null, "ON"));
      r.put("reason", reason);
      call("PUT", "/" + key + "/rules", r, admin, 422);
    }
    call("POST", "", Map.of("key", code(), "name", "Test"), admin, 422);
    call("POST", "", body("bad-key"), admin, 422);
    call("PUT", "/" + key + "/rules", rule(1, null, "INHERIT"), admin, 422);
  }

  private Map<String, Object> body(String key) {
    return Map.of("key", key, "name", "Cờ thử nghiệm", "reason", "Kiểm thử");
  }

  private Map<String, Object> rule(int revision, UUID tenant, String state) {
    Map<String, Object> rule = new HashMap<>();
    rule.put("expectedRevision", revision);
    rule.put("environment", "TEST");
    rule.put("state", state);
    rule.put("reason", "Kiểm thử");
    if (tenant != null) rule.put("tenantId", tenant);
    return rule;
  }

  private JsonNode call(String method, String path, Object body, String token, int status)
      throws Exception {
    HttpResponse<String> response =
        client.send(
            HttpRequest.newBuilder(
                    URI.create("http://localhost:" + port + "/api/v1/feature-flags" + path))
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
    return json.readTree(response.body());
  }

  private record TestSession(String token, UUID workspaceId) {}

  private String token(String role) throws Exception {
    return session(role).token();
  }

  private TestSession session(String role) throws Exception {
    JsonNode data =
        json.readTree(
                TestAccounts.registerVerified(
                        client,
                        port,
                        mail,
                        "flag-" + UUID.randomUUID() + "@example.test",
                        "long-test-password-123",
                        "LEARNING")
                    .body())
            .path("data");
    String issued = data.path("accessToken").asString();
    JsonNode claims = json.readTree(Base64.getUrlDecoder().decode(issued.split("\\.")[1]));
    JwtClaimsSet signed =
        JwtClaimsSet.builder()
            .issuer("teachmate")
            .subject(claims.path("sub").asString())
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(120))
            .claim("sid", claims.path("sid").asString())
            .claim("roles", List.of(role))
            .claim(
                "permissions", role.equals("SYSTEM_ADMIN") ? List.of("SYSTEM_MANAGE") : List.of())
            .build();
    String token =
        encoder
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), signed))
            .getTokenValue();
    UUID workspaceId =
        UUID.fromString(
            data.path("user").path("memberships").get(0).path("workspaceId").asString());
    return new TestSession(token, workspaceId);
  }

  private String code() {
    return "TEST_" + UUID.randomUUID().toString().replace("-", "").toUpperCase();
  }
}
