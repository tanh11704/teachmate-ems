package com.ems.teachmate.organization;

import static com.ems.teachmate.support.OpenApiResponses.assertMatches;
import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.Builder;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OrganizationProfileTests {
  @Value("${local.server.port}")
  int port;

  @Autowired RecordingAccountMailer accountMail;

  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate jdbc;

  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void ownerCanCreateReadAndUpdateOrganizationWithoutCrossTenantAccess() throws Exception {
    String email = "organization-" + UUID.randomUUID() + "@example.test";
    String credential = "Aa1!" + UUID.randomUUID();
    Session initial = registerTeacher(email, credential);

    HttpResponse<String> created =
        request(
            "POST",
            "/api/v1/organizations",
            profile("Trung tâm Ánh Dương", "anh-duong-" + shortId()),
            initial.token(),
            null);
    assertMatches("createOrganization", 201, created);
    JsonNode organization = json.readTree(created.body()).path("data");
    String organizationId = organization.path("id").asString();
    assertThat(organization.path("name").asString()).isEqualTo("Trung tâm Ánh Dương");
    assertThat(
            jdbc.queryForObject(
                "SELECT role FROM identity.memberships WHERE account_id = ?::uuid AND workspace_id = ?::uuid",
                String.class,
                initial.accountId(),
                organizationId))
        .isEqualTo("ORG_OWNER");

    Session owner = login(email, credential, organizationId);
    HttpResponse<String> found =
        request("GET", "/api/v1/organizations/current", null, owner.token(), organizationId);
    assertMatches("getCurrentOrganization", 200, found);
    assertThat(found.body()).contains("Trung tâm Ánh Dương", organizationId);

    HttpResponse<String> updated =
        request(
            "PUT",
            "/api/v1/organizations/current",
            profile("Học viện Ánh Dương", "hoc-vien-" + shortId()),
            owner.token(),
            organizationId);
    assertMatches("updateCurrentOrganization", 200, updated);
    assertThat(json.readTree(updated.body()).path("data").path("name").asString())
        .isEqualTo("Học viện Ánh Dương");

    HttpResponse<String> firstClassroom =
        request(
            "POST",
            "/api/v1/classrooms",
            "{\"name\":\"Toán 12A1\",\"subject\":\"Toán học\",\"gradeLevel\":\"Lớp 12\"}",
            owner.token(),
            organizationId);
    HttpResponse<String> secondClassroom =
        request(
            "POST",
            "/api/v1/classrooms",
            "{\"name\":\"Vật lý 11A2\",\"subject\":\"Vật lý\",\"gradeLevel\":\"Lớp 11\"}",
            owner.token(),
            organizationId);
    assertThat(firstClassroom.statusCode()).isEqualTo(201);
    assertThat(secondClassroom.statusCode()).isEqualTo(201);
    HttpResponse<String> organizationClassrooms =
        request("GET", "/api/v1/classrooms", null, owner.token(), organizationId);
    assertThat(organizationClassrooms.statusCode()).isEqualTo(200);
    assertThat(organizationClassrooms.body()).contains("Toán 12A1", "Vật lý 11A2");
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM classroom.classrooms WHERE workspace_id = ?::uuid",
                Integer.class,
                organizationId))
        .isEqualTo(2);

    Session outsider =
        registerTeacher("outsider-" + UUID.randomUUID() + "@example.test", credential);
    HttpResponse<String> denied =
        request("GET", "/api/v1/organizations/current", null, outsider.token(), organizationId);
    assertMatches("getCurrentOrganization", 403, denied);
    assertThat(denied.body()).doesNotContain("Học viện Ánh Dương");
  }

  @Test
  void ownerCanInviteByCodeAndInvitationIsEmailBoundSingleUse() throws Exception {
    String credential = "Aa1!" + UUID.randomUUID();
    String ownerEmail = "invitation-owner-" + UUID.randomUUID() + "@example.test";
    String invitedEmail = "invited-teacher-" + UUID.randomUUID() + "@example.test";
    String outsiderEmail = "wrong-recipient-" + UUID.randomUUID() + "@example.test";
    Session ownerInitial = registerTeacher(ownerEmail, credential);
    Session invited = registerTeacher(invitedEmail, credential);
    Session outsider = registerTeacher(outsiderEmail, credential);

    HttpResponse<String> createdOrganization =
        request(
            "POST",
            "/api/v1/organizations",
            profile("Trường Invitation", "invitation-" + shortId()),
            ownerInitial.token(),
            null);
    String organizationId =
        json.readTree(createdOrganization.body()).path("data").path("id").asString();
    Session owner = login(ownerEmail, credential, organizationId);

    HttpResponse<String> createdInvitation =
        request(
            "POST",
            "/api/v1/organizations/current/invitations",
            "{\"email\":\"" + invitedEmail + "\",\"role\":\"TEACHER\"}",
            owner.token(),
            organizationId);
    assertMatches("createOrganizationInvitation", 201, createdInvitation);
    JsonNode invitationData = json.readTree(createdInvitation.body()).path("data");
    String code = invitationData.path("code").asString();
    assertThat(code).matches("[A-Z2-9]{4}-[A-Z2-9]{4}");
    assertThat(invitationData.path("emailDelivered").asBoolean()).isFalse();
    assertThat(createdInvitation.body()).doesNotContain("tokenHash", "codeHash");

    assertMatches(
        "listOrganizationInvitations",
        200,
        request(
            "GET",
            "/api/v1/organizations/current/invitations",
            null,
            owner.token(),
            organizationId));

    HttpResponse<String> rejectedWrongAccount =
        request(
            "POST",
            "/api/v1/invitations/accept",
            "{\"secret\":\"" + code + "\"}",
            outsider.token(),
            null);
    assertMatches("acceptOrganizationInvitation", 403, rejectedWrongAccount);
    assertThat(json.readTree(rejectedWrongAccount.body()).path("code").asString())
        .isEqualTo("INVITATION_EMAIL_MISMATCH");

    HttpResponse<String> accepted =
        request(
            "POST",
            "/api/v1/invitations/accept",
            "{\"secret\":\"" + code.toLowerCase() + "\"}",
            invited.token(),
            null,
            "invite-ref");
    assertMatches("acceptOrganizationInvitation", 200, accepted);
    assertThat(json.readTree(accepted.body()).path("data").path("status").asString())
        .isEqualTo("ACCEPTED");
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM identity.memberships WHERE account_id = ?::uuid AND workspace_id = ?::uuid AND role = 'TEACHER' AND status = 'ACTIVE'",
                Integer.class,
                invited.accountId(),
                organizationId))
        .isEqualTo(1);
    String correlationId = accepted.headers().firstValue("X-Correlation-ID").orElseThrow();
    assertThat(correlationId).matches("invite-ref\\.[0-9a-f-]{36}");
    assertThat(
            jdbc.queryForObject(
                "SELECT correlation_id FROM platform.domain_event_outbox WHERE event_type = 'membership.created' AND tenant_id = ?::uuid",
                String.class,
                organizationId))
        .isEqualTo(correlationId);

    HttpResponse<String> reused =
        request(
            "POST",
            "/api/v1/invitations/accept",
            "{\"secret\":\"" + code + "\"}",
            invited.token(),
            null);
    assertMatches("acceptOrganizationInvitation", 409, reused);
    assertThat(json.readTree(reused.body()).path("code").asString())
        .isEqualTo("INVITATION_UNAVAILABLE");

    HttpResponse<String> pending =
        request(
            "POST",
            "/api/v1/organizations/current/invitations",
            "{\"email\":\"" + outsiderEmail + "\",\"role\":\"TEACHER\"}",
            owner.token(),
            organizationId);
    assertMatches("createOrganizationInvitation", 201, pending);
    String pendingId =
        json.readTree(pending.body()).path("data").path("invitation").path("id").asString();
    HttpResponse<String> revoked =
        request(
            "DELETE",
            "/api/v1/organizations/current/invitations/" + pendingId,
            null,
            owner.token(),
            organizationId);
    assertMatches("revokeOrganizationInvitation", 200, revoked);
    assertThat(json.readTree(revoked.body()).path("data").path("status").asString())
        .isEqualTo("REVOKED");
  }

  private Session registerTeacher(String email, String credential) throws Exception {
    HttpResponse<String> response =
        TestAccounts.registerVerified(client, port, accountMail, email, credential, "TEACHING");
    assertThat(response.statusCode()).isEqualTo(200);
    return session(response);
  }

  private Session login(String email, String credential, String expectedWorkspace)
      throws Exception {
    HttpResponse<String> response =
        request(
            "POST",
            "/api/v1/auth/login",
            "{\"email\":\"" + email + "\",\"password\":\"" + credential + "\"}",
            null,
            null);
    Session result = session(response);
    assertThat(response.body()).contains(expectedWorkspace, "ORGANIZATION_MANAGE");
    return result;
  }

  private Session session(HttpResponse<String> response) throws Exception {
    JsonNode data = json.readTree(response.body()).path("data");
    return new Session(
        data.path("accessToken").asString(), data.path("user").path("id").asString());
  }

  private HttpResponse<String> request(
      String method, String path, String body, String token, String tenantId) throws Exception {
    return request(method, path, body, token, tenantId, null);
  }

  private HttpResponse<String> request(
      String method, String path, String body, String token, String tenantId, String correlationId)
      throws Exception {
    Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", UUID.randomUUID().toString());
    if (token != null) builder.header("Authorization", "Bearer " + token);
    if (tenantId != null) builder.header("X-Tenant-Id", tenantId);
    if (correlationId != null) builder.header("X-Correlation-ID", correlationId);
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
