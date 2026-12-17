package com.ems.teachmate.media;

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
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ProfileMediaTests {
  private static final byte[] PNG =
      new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};

  @Value("${local.server.port}")
  int port;

  @Autowired RecordingAccountMailer accountMail;

  @Autowired ObjectMapper json;

  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void uploadsPreviewsAttachesAndDeletesReusableProfileImagesSecurely() throws Exception {
    HttpResponse<String> owner = register("media-owner-" + UUID.randomUUID() + "@example.test");
    assertThat(owner.body()).contains("/profile-defaults/account-avatar.svg");
    Session session = session(owner);

    HttpResponse<String> avatar =
        upload(session.token(), null, "ACCOUNT_AVATAR", "avatar.png", "image/png", PNG);
    assertMatches("uploadProfileImage", 200, avatar);
    JsonNode avatarData = json.readTree(avatar.body()).path("data");
    String avatarId = avatarData.path("id").asString();
    HttpResponse<String> attached =
        request(
            "PUT",
            "/api/v1/auth/me/avatar",
            "{\"mediaId\":\"" + avatarId + "\"}",
            session.token(),
            null);
    assertMatches("updateCurrentAccountAvatar", 200, attached);
    assertThat(attached.body()).contains("/api/v1/media/" + avatarId + "/content");
    HttpResponse<byte[]> content =
        client.send(
            get("/api/v1/media/" + avatarId + "/content"), HttpResponse.BodyHandlers.ofByteArray());
    assertMatches("getProfileImageContent", 200, content);
    assertThat(content.headers().firstValue("Content-Type")).contains("image/png");
    assertThat(content.body()).isEqualTo(PNG);

    HttpResponse<String> logo =
        upload(session.token(), null, "ORGANIZATION_LOGO", "school.png", "image/png", PNG);
    String logoId = json.readTree(logo.body()).path("data").path("id").asString();
    HttpResponse<String> organization =
        request(
            "POST",
            "/api/v1/organizations",
            "{\"name\":\"Trường Sao Mai\",\"slug\":\"sao-mai-"
                + UUID.randomUUID().toString().substring(0, 8)
                + "\",\"logoMediaId\":\""
                + logoId
                + "\"}",
            session.token(),
            null);
    assertThat(organization.statusCode()).isEqualTo(201);
    assertThat(organization.body()).contains("/api/v1/media/" + logoId + "/content");

    Session outsider = session(register("media-outsider-" + UUID.randomUUID() + "@example.test"));
    HttpResponse<String> denied =
        request("DELETE", "/api/v1/media/" + avatarId, null, outsider.token(), null);
    assertMatches("deleteProfileImage", 403, denied);
    HttpResponse<String> deleted =
        request("DELETE", "/api/v1/media/" + avatarId, null, session.token(), null);
    assertMatches("deleteProfileImage", 204, deleted);
    HttpResponse<byte[]> missing =
        client.send(
            get("/api/v1/media/" + avatarId + "/content"), HttpResponse.BodyHandlers.ofByteArray());
    assertThat(missing.statusCode()).isEqualTo(404);
  }

  @Test
  void rejectsNonImageProfileUploads() throws Exception {
    Session session = session(register("media-pdf-" + UUID.randomUUID() + "@example.test"));
    HttpResponse<String> response =
        upload(
            session.token(),
            null,
            "ACCOUNT_AVATAR",
            "document.pdf",
            "application/pdf",
            "%PDF-1.7".getBytes(StandardCharsets.US_ASCII));
    assertMatches("uploadProfileImage", 422, response);
    assertThat(response.body()).contains("IMAGE_TYPE_NOT_ALLOWED");
  }

  @Test
  void teacherUploadsQuestionImageInsideCurrentWorkspace() throws Exception {
    Session session = session(register("question-image-" + UUID.randomUUID() + "@example.test"));
    HttpResponse<String> response = uploadQuestionImage(session, "graph.png", "image/png", PNG);

    assertMatches("uploadQuestionImage", 200, response);
    JsonNode data = json.readTree(response.body()).path("data");
    assertThat(data.path("purpose").asString()).isEqualTo("QUESTION_CONTENT");
    assertThat(data.path("url").asString()).contains("/api/v1/media/question-images/");
    HttpRequest contentRequest =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + data.path("url").asString()))
            .header("Authorization", "Bearer " + session.token())
            .header("X-Tenant-Id", session.tenantId())
            .GET()
            .build();
    HttpResponse<byte[]> content =
        client.send(contentRequest, HttpResponse.BodyHandlers.ofByteArray());
    assertMatches("getQuestionImageContent", 200, content);
    assertThat(content.body()).isEqualTo(PNG);
  }

  private HttpResponse<String> register(String email) throws Exception {
    return TestAccounts.registerVerified(
        client, port, accountMail, email, "long-test-password-123", "TEACHING");
  }

  private Session session(HttpResponse<String> response) throws Exception {
    JsonNode data = json.readTree(response.body()).path("data");
    return new Session(
        data.path("accessToken").asString(),
        data.path("user").path("memberships").get(0).path("workspaceId").asString());
  }

  private HttpResponse<String> uploadQuestionImage(
      Session session, String fileName, String contentType, byte[] bytes) throws Exception {
    String boundary = "ExamTwin" + UUID.randomUUID();
    byte[] prefix =
        ("--"
                + boundary
                + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\""
                + fileName
                + "\"\r\nContent-Type: "
                + contentType
                + "\r\n\r\n")
            .getBytes(StandardCharsets.UTF_8);
    byte[] suffix = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
    byte[] body = new byte[prefix.length + bytes.length + suffix.length];
    System.arraycopy(prefix, 0, body, 0, prefix.length);
    System.arraycopy(bytes, 0, body, prefix.length, bytes.length);
    System.arraycopy(suffix, 0, body, prefix.length + bytes.length, suffix.length);
    HttpRequest request =
        HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/api/v1/media/question-images"))
            .header("Authorization", "Bearer " + session.token())
            .header("X-Tenant-Id", session.tenantId())
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .POST(HttpRequest.BodyPublishers.ofByteArray(body))
            .build();
    return client.send(request, HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> upload(
      String token,
      String workspaceId,
      String purpose,
      String fileName,
      String contentType,
      byte[] bytes)
      throws Exception {
    String boundary = "ExamTwin" + UUID.randomUUID();
    byte[] prefix =
        ("--"
                + boundary
                + "\r\nContent-Disposition: form-data; name=\"purpose\"\r\n\r\n"
                + purpose
                + "\r\n--"
                + boundary
                + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\""
                + fileName
                + "\"\r\nContent-Type: "
                + contentType
                + "\r\n\r\n")
            .getBytes(StandardCharsets.UTF_8);
    byte[] suffix = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
    byte[] body = new byte[prefix.length + bytes.length + suffix.length];
    System.arraycopy(prefix, 0, body, 0, prefix.length);
    System.arraycopy(bytes, 0, body, prefix.length, bytes.length);
    System.arraycopy(suffix, 0, body, prefix.length + bytes.length, suffix.length);
    Builder builder =
        HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/api/v1/media/profile-images"))
            .header("Authorization", "Bearer " + token)
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .POST(HttpRequest.BodyPublishers.ofByteArray(body));
    if (workspaceId != null) builder.header("X-Tenant-Id", workspaceId);
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpRequest get(String path) {
    return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
  }

  private HttpResponse<String> request(
      String method, String path, String body, String token, String workspaceId) throws Exception {
    Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json");
    if (token != null) builder.header("Authorization", "Bearer " + token);
    if (workspaceId != null) builder.header("X-Tenant-Id", workspaceId);
    builder.method(
        method,
        body == null
            ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(body));
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private record Session(String token, String tenantId) {}
}
