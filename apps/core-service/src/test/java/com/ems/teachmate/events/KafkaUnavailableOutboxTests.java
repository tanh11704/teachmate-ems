package com.ems.teachmate.events;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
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
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "teachmate.events.kafka.enabled=true",
      "spring.kafka.bootstrap-servers=localhost:1",
      "spring.kafka.producer.properties.max.block.ms=500",
      "spring.kafka.producer.properties.request.timeout.ms=500",
      "spring.kafka.producer.properties.delivery.timeout.ms=1000",
      "teachmate.events.kafka.send-timeout=PT2S",
      "teachmate.events.kafka.max-attempts=1",
      "teachmate.events.kafka.fixed-delay=PT0.1S"
    })
class KafkaUnavailableOutboxTests {
  @Value("${local.server.port}")
  int port;

  @Autowired RecordingAccountMailer mail;
  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate jdbc;

  @Test
  void classroomCreationCommitsPromptlyAndRemainsPendingAcrossBrokerRetries() throws Exception {
    HttpClient client = HttpClient.newHttpClient();
    HttpResponse<String> registration =
        TestAccounts.registerVerified(
            client,
            port,
            mail,
            "outage-" + UUID.randomUUID() + "@example.test",
            "long-test-password-123",
            "TEACHING");
    JsonNode session = json.readTree(registration.body()).path("data");
    String tenant = session.path("user").path("memberships").get(0).path("workspaceId").asString();
    HttpRequest request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/classrooms"))
            .timeout(Duration.ofSeconds(5))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer " + session.path("accessToken").asString())
            .header("X-Tenant-Id", tenant)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .POST(
                HttpRequest.BodyPublishers.ofString(
                    "{\"name\":\"Outage class\",\"subject\":\"Math\"}"))
            .build();
    long startedAt = System.nanoTime();
    HttpResponse<String> created = client.send(request, HttpResponse.BodyHandlers.ofString());
    Duration elapsed = Duration.ofNanos(System.nanoTime() - startedAt);
    assertThat(created.statusCode())
        .as("Create classroom response: %s", created.body())
        .isEqualTo(201);
    assertThat(elapsed).isLessThan(Duration.ofSeconds(3));
    String classroomId = json.readTree(created.body()).path("data").path("id").asString();
    long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
    Map<String, Object> event;
    do {
      event =
          jdbc.queryForMap(
              """
          SELECT event_type, status, attempts FROM platform.domain_event_outbox
          WHERE tenant_id = ?::uuid AND aggregate_id = ?::uuid
          """,
              tenant,
              classroomId);
      assertThat(event)
          .containsEntry("event_type", "classroom.created")
          .containsEntry("status", "PENDING");
      if (((Number) event.get("attempts")).intValue() >= 2) break;
      Thread.sleep(100);
    } while (System.nanoTime() < deadline);
    assertThat(((Number) event.get("attempts")).intValue()).isGreaterThanOrEqualTo(2);
  }
}
