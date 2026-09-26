package com.ems.teachmate.organization;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TestcontainersConfiguration;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OrganizationProfileTests {
  @Value("${local.server.port}")
  int port;

  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate jdbc;

  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void ownerCanCreateReadAndUpdateOrganizationWithoutCrossTenantAccess() throws Exception {
    var email = "organization-" + UUID.randomUUID() + "@example.test";
    var credential = "Aa1!" + UUID.randomUUID();
    var initial = registerTeacher(email, credential);

    var created =
        request(
            "POST",
            "/api/v1/organizations",
            profile("Trung tâm Ánh Dương", "anh-duong-" + shortId()),
            initial.token(),
            null);
    assertThat(created.statusCode()).isEqualTo(201);
    var organization = json.readTree(created.body()).path("data");
    var organizationId = organization.path("id").asString();
    assertThat(organization.path("name").asString()).isEqualTo("Trung tâm Ánh Dương");
    assertThat(
            jdbc.queryForObject(
                "SELECT role FROM identity.memberships WHERE account_id = ?::uuid AND workspace_id = ?::uuid",
                String.class,
                initial.accountId(),
                organizationId))
        .isEqualTo("ORG_OWNER");

    var owner = login(email, credential, organizationId);
    var found =
        request("GET", "/api/v1/organizations/current", null, owner.token(), organizationId);
    assertThat(found.statusCode()).isEqualTo(200);
    assertThat(found.body()).contains("Trung tâm Ánh Dương", organizationId);

    var updated =
        request(
            "PUT",
            "/api/v1/organizations/current",
            profile("Học viện Ánh Dương", "hoc-vien-" + shortId()),
            owner.token(),
            organizationId);
    assertThat(updated.statusCode()).isEqualTo(200);
    assertThat(json.readTree(updated.body()).path("data").path("name").asString())
        .isEqualTo("Học viện Ánh Dương");

    var firstClassroom =
        request(
            "POST",
            "/api/v1/classrooms",
            "{\"name\":\"Toán 12A1\",\"subject\":\"Toán học\",\"gradeLevel\":\"Lớp 12\"}",
            owner.token(),
            organizationId);
    var secondClassroom =
        request(
            "POST",
            "/api/v1/classrooms",
            "{\"name\":\"Vật lý 11A2\",\"subject\":\"Vật lý\",\"gradeLevel\":\"Lớp 11\"}",
            owner.token(),
            organizationId);
    assertThat(firstClassroom.statusCode()).isEqualTo(201);
    assertThat(secondClassroom.statusCode()).isEqualTo(201);
    var organizationClassrooms =
        request("GET", "/api/v1/classrooms", null, owner.token(), organizationId);
    assertThat(organizationClassrooms.statusCode()).isEqualTo(200);
    assertThat(organizationClassrooms.body()).contains("Toán 12A1", "Vật lý 11A2");
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM classroom.classrooms WHERE workspace_id = ?::uuid",
                Integer.class,
                organizationId))
        .isEqualTo(2);

    var outsider = registerTeacher("outsider-" + UUID.randomUUID() + "@example.test", credential);
    var denied =
        request("GET", "/api/v1/organizations/current", null, outsider.token(), organizationId);
    assertThat(denied.statusCode()).isEqualTo(403);
    assertThat(denied.body()).doesNotContain("Học viện Ánh Dương");
  }

  @Test
  void ownerCanInviteByCodeAndInvitationIsEmailBoundSingleUse() throws Exception {
    var credential = "Aa1!" + UUID.randomUUID();
    var ownerEmail = "invitation-owner-" + UUID.randomUUID() + "@example.test";
    var invitedEmail = "invited-teacher-" + UUID.randomUUID() + "@example.test";
    var outsiderEmail = "wrong-recipient-" + UUID.randomUUID() + "@example.test";
    var ownerInitial = registerTeacher(ownerEmail, credential);
    var invited = registerTeacher(invitedEmail, credential);
    var outsider = registerTeacher(outsiderEmail, credential);

    var createdOrganization =
        request(
            "POST",
            "/api/v1/organizations",
            profile("Trường Invitation", "invitation-" + shortId()),
            ownerInitial.token(),
            null);
    var organizationId =
        json.readTree(createdOrganization.body()).path("data").path("id").asString();
    var owner = login(ownerEmail, credential, organizationId);

    var createdInvitation =
        request(
            "POST",
            "/api/v1/organizations/current/invitations",
            "{\"email\":\"" + invitedEmail + "\",\"role\":\"TEACHER\"}",
            owner.token(),
            organizationId);
    assertThat(createdInvitation.statusCode()).isEqualTo(201);
    var invitationData = json.readTree(createdInvitation.body()).path("data");
    var code = invitationData.path("code").asString();
    assertThat(code).matches("[A-Z2-9]{4}-[A-Z2-9]{4}");
    assertThat(invitationData.path("emailDelivered").asBoolean()).isFalse();
    assertThat(createdInvitation.body()).doesNotContain("tokenHash", "codeHash");

    var rejectedWrongAccount =
        request(
            "POST",
            "/api/v1/invitations/accept",
            "{\"secret\":\"" + code + "\"}",
            outsider.token(),
            null);
    assertThat(rejectedWrongAccount.statusCode()).isEqualTo(403);
    assertThat(json.readTree(rejectedWrongAccount.body()).path("code").asString())
        .isEqualTo("INVITATION_EMAIL_MISMATCH");

    var accepted =
        request(
            "POST",
            "/api/v1/invitations/accept",
            "{\"secret\":\"" + code.toLowerCase() + "\"}",
            invited.token(),
            null);
    assertThat(accepted.statusCode()).isEqualTo(200);
    assertThat(json.readTree(accepted.body()).path("data").path("status").asString())
        .isEqualTo("ACCEPTED");
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM identity.memberships WHERE account_id = ?::uuid AND workspace_id = ?::uuid AND role = 'TEACHER' AND status = 'ACTIVE'",
                Integer.class,
                invited.accountId(),
                organizationId))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM platform.domain_event_outbox WHERE event_type = 'membership.created' AND tenant_id = ?::uuid",
                Integer.class,
                organizationId))
        .isEqualTo(1);

    var reused =
        request(
            "POST",
            "/api/v1/invitations/accept",
            "{\"secret\":\"" + code + "\"}",
            invited.token(),
            null);
    assertThat(reused.statusCode()).isEqualTo(409);
    assertThat(json.readTree(reused.body()).path("code").asString())
        .isEqualTo("INVITATION_UNAVAILABLE");
  }

  private Session registerTeacher(String email, String credential) throws Exception {
    var response =
        request(
            "POST",
            "/api/v1/auth/register",
            "{\"email\":\""
                + email
                + "\",\"password\":\""
                + credential
                + "\",\"intent\":\"TEACHING\"}",
            null,
            null);
    assertThat(response.statusCode()).isEqualTo(201);
    return session(response);
  }

  private Session login(String email, String credential, String expectedWorkspace)
      throws Exception {
    var response =
        request(
            "POST",
            "/api/v1/auth/login",
            "{\"email\":\"" + email + "\",\"password\":\"" + credential + "\"}",
            null,
            null);
    var result = session(response);
    assertThat(response.body()).contains(expectedWorkspace, "ORGANIZATION_MANAGE");
    return result;
  }

  private Session session(HttpResponse<String> response) throws Exception {
    var data = json.readTree(response.body()).path("data");
    return new Session(
        data.path("accessToken").asString(), data.path("user").path("id").asString());
  }

  private HttpResponse<String> request(
      String method, String path, String body, String token, String tenantId) throws Exception {
    var builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", UUID.randomUUID().toString());
    if (token != null) builder.header("Authorization", "Bearer " + token);
    if (tenantId != null) builder.header("X-Tenant-Id", tenantId);
    builder.method(
        method,
        body == null
            ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(body));
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private String profile(String name, String slug) {
    return """
        {"name":"%s","slug":"%s","description":"Đào tạo chất lượng cao",\
        "contactEmail":"contact@example.test","phone":"+84 901 234 567",\
        "website":"https://example.test","address":"Hà Nội"}
        """
        .formatted(name, slug);
  }

  private String shortId() {
    return UUID.randomUUID().toString().substring(0, 8);
  }

  private record Session(String token, String accountId) {}
}
