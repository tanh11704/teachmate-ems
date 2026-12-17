package com.ems.teachmate.observability;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.startupcheck.OneShotStartupCheckStrategy;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

class PrometheusRulesTests {
  @Test
  void evaluatesDegradedOutboxAlertsAlongsideExistingRules() {
    Path infrastructure = Path.of("..", "..", "infrastructure").toAbsolutePath().normalize();
    String rules = "deploy/observability/rules.yaml";
    String fixture = "observability/tests/rules.test.yaml";

    try (GenericContainer<?> promtool =
        new GenericContainer<>(DockerImageName.parse("prom/prometheus:v3.5.5"))
            .withCopyFileToContainer(
                MountableFile.forHostPath(infrastructure.resolve(rules)), "/repo/" + rules)
            .withCopyFileToContainer(
                MountableFile.forHostPath(infrastructure.resolve(fixture)), "/repo/" + fixture)
            .withCreateContainerCmdModifier(command -> command.withEntrypoint("/bin/promtool"))
            .withCommand("test", "rules", "/repo/" + fixture)
            .withStartupCheckStrategy(new OneShotStartupCheckStrategy())
            .withStartupAttempts(1)) {
      promtool.start();
    }
  }
}
