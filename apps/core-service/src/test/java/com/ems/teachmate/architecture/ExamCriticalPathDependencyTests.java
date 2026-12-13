package com.ems.teachmate.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class ExamCriticalPathDependencyTests {
  private static final Pattern EXTERNAL_CLIENT_IMPORT =
      Pattern.compile(
          "^\\s*import\\s+(?:static\\s+)?(?:org\\.apache\\.kafka|org\\.springframework\\.kafka"
              + "|com\\.clickhouse|org\\.springframework\\.web\\.client"
              + "|org\\.springframework\\.web\\.reactive|java\\.net\\.http)\\.");

  @Test
  void examPackagesDoNotImportKafkaClickHouseOrOutboundHttpClients() throws IOException {
    Path source = Path.of(System.getProperty("user.dir"), "src/main/java/com/ems/teachmate");
    List<String> violations = new ArrayList<>();
    for (String context : List.of("attempt", "assessment")) {
      try (Stream<Path> paths = Files.walk(source.resolve(context))) {
        List<Path> javaFiles = paths.filter(path -> path.toString().endsWith(".java")).toList();
        assertThat(javaFiles).as("exam sources in %s", context).isNotEmpty();
        for (Path file : javaFiles) {
          for (String line : Files.readAllLines(file)) {
            if (EXTERNAL_CLIENT_IMPORT.matcher(line).find()) {
              violations.add(source.relativize(file) + ": " + line.trim());
            }
          }
        }
      }
    }
    assertThat(violations).isEmpty();
  }
}
