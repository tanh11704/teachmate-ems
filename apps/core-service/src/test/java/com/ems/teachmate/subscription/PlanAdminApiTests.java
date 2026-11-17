package com.ems.teachmate.subscription;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.subscription.application.port.out.PlanStore;
import com.ems.teachmate.subscription.domain.model.SubscriberKind;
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
class PlanAdminApiTests {
  @Value("${local.server.port}")
  int port;

  @Autowired ObjectMapper json;
  @Autowired RecordingAccountMailer mail;
  @Autowired JwtEncoder encoder;
  @Autowired PlanStore store;
  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void adminWritesReadModelsDefaultsAndPagesAudit() throws Exception {
    String token = token("SYSTEM_ADMIN");
    String code = code();
    JsonNode created = call("POST", "/plans", body(code), token, 201).path("data");
    assertThat(created.path("currentVersion").asInt()).isEqualTo(1);
    assertThat(created.path("versions").get(0).path("terms").has("features")).isTrue();
    assertThat(call("GET", "/catalog", null, token, 200).path("data").path("features").size())
        .isEqualTo(3);
    assertThat(call("GET", "/plans", null, token, 200).path("data").get(0).has("isDefaultFor"))
        .isTrue();
    assertThat(call("GET", "/plans/" + code, null, token, 200).path("data").path("code").asString())
        .isEqualTo(code);
    Object version =
        Map.of(
            "expectedLatestVersion",
            1,
            "terms",
            body(code).get("terms"),
            "changeNote",
            "Nâng gói",
            "effectiveFrom",
            Instant.now().plusSeconds(120).toString());
    assertThat(
            call("POST", "/plans/" + code + "/versions", version, token, 201)
                .path("data")
                .path("versions")
                .get(1)
                .path("status")
                .asString())
        .isEqualTo("SCHEDULED");
    assertThat(
            call("POST", "/plans/" + code + "/versions", version, token, 409)
                .path("code")
                .asString())
        .isEqualTo("PLAN_VERSION_CONFLICT");
    call("GET", "/default-plans", null, token, 200);
    call("PUT", "/default-plans/ACCOUNT", Map.of("planCode", code), token, 422);
    UUID original = store.findDefault(SubscriberKind.PERSONAL).orElseThrow().id();
    try {
      call("PUT", "/default-plans/PERSONAL", Map.of("planCode", code), token, 200);
    } finally {
      store.assignDefault(
          SubscriberKind.PERSONAL,
          original,
          UUID.fromString(created.path("versions").get(0).path("createdBy").asString()),
          Instant.now());
    }
    String path = "/plan-changes?planCode=" + code + "&limit=2";
    JsonNode first = call("GET", path, null, token, 200).path("data");
    JsonNode second =
        call("GET", path + "&cursor=" + first.path("nextCursor").asString(), null, token, 200)
            .path("data");
    assertThat(first.path("hasMore").asBoolean()).isTrue();
    assertThat(second.path("hasMore").asBoolean()).isFalse();
    assertThat(
            List.of(
                first.path("items").get(0).path("id").asString(),
                first.path("items").get(1).path("id").asString(),
                second.path("items").get(0).path("id").asString()))
        .doesNotHaveDuplicates();
  }

  @Test
  void rejectsRolesInvalidTermsDatesConflictsAndBadQueries() throws Exception {
    for (String role : List.of("TEACHER", "ORG_OWNER")) {
      String denied = token(role);
      call("GET", "/plans", null, denied, 403);
      call("POST", "/plans", body(code()), denied, 403);
    }
    String token = token("SYSTEM_ADMIN");
    String code = code();
    Map<String, Object> body = body(code);
    call("POST", "/plans", body, token, 201);
    assertThat(call("POST", "/plans", body, token, 409).path("code").asString())
        .isEqualTo("PLAN_CODE_TAKEN");
    assertThat(call("GET", "/plans/" + code(), null, token, 404).path("code").asString())
        .isEqualTo("PLAN_NOT_FOUND");
    String valid = json.writeValueAsString(body);
    for (String invalid :
        List.of(
            valid.replace("\"limit\":10", "\"limit\":-1"),
            valid.replace("QUESTION_IMPORT", "UNKNOWN")))
      call("POST", "/plans", invalid, token, 422);
    Map<String, Object> invalid = new HashMap<>(body);
    invalid.put("terms", Map.of("features", List.of(), "quotas", List.of()));
    assertThat(call("POST", "/plans", invalid, token, 422).path("detail").asString())
        .contains("Học sinh hoạt động", "Lớp đang mở", "Giáo viên");
    invalid = new HashMap<>(body);
    invalid.put("effectiveFrom", Instant.EPOCH.toString());
    assertThat(call("POST", "/plans", invalid, token, 422).path("code").asString())
        .isEqualTo("PLAN_EFFECTIVE_DATE_INVALID");
    assertThat(
            call("PUT", "/default-plans/ORGANIZATION", Map.of("planCode", code), token, 422)
                .path("code")
                .asString())
        .isEqualTo("PLAN_AUDIENCE_MISMATCH");
    for (String query : List.of("limit=0", "limit=101", "cursor=bad"))
      assertThat(
              call("GET", "/plan-changes?" + query, null, token, 422)
                  .path("errors")
                  .get(0)
                  .path("field")
                  .asString())
          .isEqualTo(query.startsWith("limit") ? "/limit" : "/cursor");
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
    return json.readTree(response.body());
  }

  private String token(String role) throws Exception {
    String issued =
        json.readTree(
                TestAccounts.registerVerified(
                        client,
                        port,
                        mail,
                        "plan-" + UUID.randomUUID() + "@example.test",
                        "long-test-password-123",
                        "LEARNING")
                    .body())
            .path("data")
            .path("accessToken")
            .asString();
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
    return encoder
        .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), signed))
        .getTokenValue();
  }

  private String code() {
    return "TEST_" + UUID.randomUUID().toString().replace("-", "").toUpperCase();
  }

  private Map<String, Object> body(String code) {
    return Map.of(
        "code",
        code,
        "name",
        "Gói kiểm thử",
        "audience",
        "TEACHER",
        "changeNote",
        "Khởi tạo",
        "terms",
        Map.of(
            "features",
            List.of("QUESTION_IMPORT"),
            "quotas",
            List.of("ACTIVE_STUDENTS", "CLASSROOMS", "TEACHER_SEATS").stream()
                .map(q -> Map.of("code", q, "limit", 10, "unlimited", false))
                .toList()));
  }
}
