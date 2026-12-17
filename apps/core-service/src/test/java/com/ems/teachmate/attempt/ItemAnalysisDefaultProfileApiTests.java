package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.assessment.application.port.out.ItemResponseSource;
import java.security.SecureRandom;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

@ActiveProfiles(inheritProfiles = false)
@TestPropertySource(
    properties = {
      "teachmate.feature-flags.environment=PRODUCTION",
      "teachmate.media.storage.provider=memory",
      "teachmate.api-protection.rate-limit.provider=memory",
      "teachmate.subscription.expiry.enabled=false",
      "teachmate.events.kafka.enabled=false"
    })
class ItemAnalysisDefaultProfileApiTests extends AttemptApiFixture {
  @Autowired ItemResponseSource results;

  @DynamicPropertySource
  static void configureTestSigningKey(DynamicPropertyRegistry registry) {
    byte[] key = new byte[32];
    new SecureRandom().nextBytes(key);
    String encoded = Base64.getEncoder().encodeToString(key);
    registry.add("AUTH_JWT_SECRET", () -> encoded);
  }

  @Test
  void servesConnectedEmptyReportWithTheDefaultProductionAdapter() throws Exception {
    assertThat(context.getEnvironment().getActiveProfiles()).isEmpty();
    assertThat(results.getClass().getSimpleName()).isEqualTo("AttemptItemResponseSource");
    Scenario exam = scenario(1, 600, 0, 1800);
    at(NOW.plusSeconds(3600));
    String path =
        exam.assessmentPath() + "/publications/" + exam.publicationId() + "/item-analysis";

    JsonNode report = data(read(exam.teacher(), path), 200);

    assertThat(report.path("assessmentId").asString()).isEqualTo(exam.assessmentId().toString());
    assertThat(report.path("publicationId").asString()).isEqualTo(exam.publicationId().toString());
    assertThat(report.path("revisionNumber").asInt()).isEqualTo(1);
    assertThat(report.path("title").asString()).isEqualTo("Ôn tập phân số");
    assertThat(report.path("dataSourceStatus").asString()).isEqualTo("CONNECTED");
    JsonNode statistics = report.path("statistics");
    assertThat(statistics.path("attemptSampleSize").asInt(-1)).isZero();
    assertThat(statistics.path("items").size()).isEqualTo(1);
    assertThat(statistics.path("items").get(0).path("sampleSize").asInt(-1)).isZero();
    assertThat(statistics.path("items").get(0).path("correctRate").isNull()).isTrue();
    assertThat(report.path("blueprintCoverage").isNull()).isTrue();
  }

  @Test
  void studentAttemptNeverIncludesGradingKeys() throws Exception {
    Scenario exam = scenario(1, 600, 0, 1800);
    at(NOW);
    JsonNode started = data(start(exam.student(), exam.assignmentId()), 201);
    assertThat(started.path("items").get(0).path("options").size()).isEqualTo(4);
    assertPrivate(started);
    assertPrivate(
        data(read(exam.student(), PATH + "/" + started.path("attemptId").asString()), 200));
  }
}
