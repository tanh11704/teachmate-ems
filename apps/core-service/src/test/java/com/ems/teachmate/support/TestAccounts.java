package com.ems.teachmate.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import tools.jackson.databind.ObjectMapper;

public final class TestAccounts {
  private TestAccounts() {}

  public static HttpResponse<String> registerVerified(
      HttpClient client,
      int port,
      RecordingAccountMailer mail,
      String email,
      String password,
      String intent)
      throws Exception {
    ObjectMapper json = new ObjectMapper();
    HttpResponse<String> accepted =
        post(
            client,
            port,
            "register",
            json.writeValueAsString(
                Map.of("email", email, "password", password, "intent", intent)));
    assertThat(accepted.statusCode())
        .as("Registration response: %s", accepted.body())
        .isEqualTo(202);
    assertThat(accepted.headers().firstValue("Set-Cookie")).isEmpty();
    HttpResponse<String> verified =
        post(
            client,
            port,
            "email-verifications/confirm",
            json.writeValueAsString(
                Map.of("token", mail.awaitVerificationToken(email), "password", password)));
    assertThat(verified.statusCode()).isEqualTo(200);
    assertThat(verified.headers().firstValue("Set-Cookie")).isPresent();
    return verified;
  }

  public static HttpResponse<String> post(HttpClient client, int port, String endpoint, String body)
      throws Exception {
    return client.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/" + endpoint))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }
}
