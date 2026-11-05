package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.ems.teachmate.identity.application.port.out.ExternalIdentityVerifier;
import com.ems.teachmate.identity.application.port.out.ExternalIdentityVerifier.VerifiedIdentity;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;

class PlatformTaxonomyFoundationApiTests extends CurriculumApiTestSupport {
  @MockitoBean ExternalIdentityVerifier identities;

  @Test
  void adminCanLoginWithPlatformMembership() throws Exception {
    Account admin = register("TEACHING");
    UUID platform = UUID.fromString("00000000-0000-4000-8000-000000000001");
    addMembership(admin.accountId(), platform, "SYSTEM_ADMIN");
    Account authenticated = login(admin);
    JsonNode user = data(send("GET", "/api/v1/auth/me", null, authenticated, null));
    boolean found = false;
    for (JsonNode membership : user.path("memberships")) {
      if (membership.path("workspaceId").asString().equals(platform.toString())) {
        assertThat(membership.path("workspaceType").asString()).isEqualTo("PLATFORM");
        assertThat(membership.path("workspaceName").asString()).isEqualTo("Nền tảng TeachMate");
        assertThat(membership.path("roles").toString()).contains("SYSTEM_ADMIN");
        found = true;
      }
    }
    assertThat(found).isTrue();
  }

  @Test
  void onlyPlatformMemberCanReadPlatformDraftSubjects() throws Exception {
    Account admin = register("TEACHING");
    UUID platform = UUID.fromString("00000000-0000-4000-8000-000000000001");
    addMembership(admin.accountId(), platform, "SYSTEM_ADMIN");
    Account authenticated = login(admin);
    HttpResponse<String> allowed = send("GET", API + "/subjects", null, authenticated, platform);
    assertThat(allowed.statusCode()).isEqualTo(200);
    assertThat(data(allowed).isArray()).isTrue();
    Account teacher = register("TEACHING");
    assertProblem(
        send("GET", API + "/subjects", null, teacher, platform), 403, "CROSS_TENANT_ACCESS_DENIED");
  }

  @Test
  void systemAccountCannotLoginWithPasswordOrGoogleEmail() throws Exception {
    String email = "taxonomy-system@teachmate.invalid";
    assertProblem(
        send(
            "POST",
            "/api/v1/auth/login",
            "{\"email\":\"" + email + "\",\"password\":\"test-password-123\"}",
            null,
            null),
        401,
        "INVALID_CREDENTIALS");
    when(identities.verifyGoogle("test-taxonomy-google"))
        .thenReturn(new VerifiedIdentity("test-taxonomy-subject", email, true));
    HttpResponse<String> google =
        send(
            "POST",
            "/api/v1/auth/google",
            "{\"credential\":\"test-taxonomy-google\",\"intent\":\"TEACHING\"}",
            null,
            null);
    assertProblem(google, 401, "INVALID_CREDENTIALS");
    assertThat(
            jdbc.queryForMap(
                "SELECT status, password_hash, google_subject FROM identity.accounts WHERE email = ?",
                email))
        .containsEntry("status", "DISABLED")
        .containsEntry("password_hash", null)
        .containsEntry("google_subject", null);
  }
}
