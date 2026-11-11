package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.questionbank.application.query.AttemptQuestionContent;
import com.ems.teachmate.questionbank.application.query.QuestionGradingKey;
import com.ems.teachmate.questionbank.application.query.QuestionRevisionConcept;
import com.ems.teachmate.questionbank.application.query.QuestionRevisionView;
import com.ems.teachmate.questionbank.domain.exception.UnsupportedQuestionSnapshotSchemaException;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.questionbank.infrastructure.persistence.snapshot.QuestionSnapshotCodec;
import com.ems.teachmate.questionbank.infrastructure.persistence.snapshot.QuestionSnapshotMapper;
import com.ems.teachmate.questionbank.presentation.controller.QuestionMetadataController;
import com.ems.teachmate.questionbank.presentation.mapper.QuestionRevisionViewMapper;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

class QuestionSnapshotCompatibilityTests {
  private final ObjectMapper json = JsonMapper.builder().findAndAddModules().build();
  private final QuestionSnapshotCodec codec =
      new QuestionSnapshotCodec(Mappers.getMapper(QuestionSnapshotMapper.class));

  @Test
  void frozenV1FixtureDecodesWithoutDomainJacksonSerialization() throws Exception {
    String stored;
    try (InputStream stream = getClass().getResourceAsStream("/question-snapshots/v1-mcq.json")) {
      stored = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
    }
    Question question = codec.decode(stored);
    assertGrading(question);
    String encoded = codec.encode(question, Map.of());
    assertThat(codec.decode(encoded)).isEqualTo(question);
    ObjectNode expected = (ObjectNode) json.readTree(stored);
    expected.put("schemaVersion", 2);
    expected.putArray("conceptMappings");
    assertThat(json.readTree(encoded)).isEqualTo(expected);
    assertThat(json.readTree(encoded).path("schemaVersion").asInt()).isEqualTo(2);
    assertThat(
            json.valueToTree(
                    Mappers.getMapper(QuestionRevisionViewMapper.class).toView(question, List.of()))
                .has("schemaVersion"))
        .isFalse();
  }

  @Test
  void revisionEndpointUsesDedicatedApiView() throws Exception {
    assertThat(
            QuestionMetadataController.class
                .getDeclaredMethod("revision", TenantContext.class, UUID.class, int.class)
                .getReturnType())
        .isEqualTo(QuestionRevisionView.class);
  }

  @Test
  void unknownOrMalformedSchemaFailsClosed() {
    for (String invalid :
        new String[] {
          "{\"schemaVersion\":2}",
          "{\"schemaVersion\":\"1\"}",
          "{\"schemaVersion\":4294967297}",
          "[]"
        })
      assertThatThrownBy(() -> codec.decode(invalid))
          .isInstanceOf(UnsupportedQuestionSnapshotSchemaException.class);
  }

  @Test
  void malformedV2MappingsFailClosedOnBothReadPaths() throws Exception {
    String stored;
    try (InputStream stream = getClass().getResourceAsStream("/question-snapshots/v2-mcq.json")) {
      stored = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
    }
    for (int invalidCase = 0; invalidCase < 4; invalidCase++) {
      ObjectNode document = (ObjectNode) json.readTree(stored);
      ArrayNode mappings = (ArrayNode) document.path("conceptMappings");
      if (invalidCase == 0) ((ObjectNode) mappings.get(0)).putNull("conceptId");
      if (invalidCase == 1)
        ((ObjectNode) mappings.get(1))
            .put("conceptId", mappings.get(0).path("conceptId").asString());
      if (invalidCase == 2) ((ObjectNode) mappings.get(1)).put("primary", true);
      if (invalidCase == 3)
        for (int index = 0; index < 10; index++) mappings.add(mappings.get(0).deepCopy());
      String invalid = json.writeValueAsString(document);
      assertThatThrownBy(() -> codec.decode(invalid))
          .isInstanceOf(UnsupportedQuestionSnapshotSchemaException.class);
      assertThatThrownBy(() -> codec.decodeConceptMappings(invalid))
          .isInstanceOf(UnsupportedQuestionSnapshotSchemaException.class);
    }
  }

  @Test
  void revisionConceptOrderUsesPrimaryNameNullsLastAndId() throws Exception {
    String stored;
    try (InputStream stream = getClass().getResourceAsStream("/question-snapshots/v1-mcq.json")) {
      stored = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
    }
    UUID first = new UUID(0, 1);
    UUID second = new UUID(0, 2);
    QuestionRevisionConcept main =
        new QuestionRevisionConcept(second, true, "Z", null, null, null, null);
    QuestionRevisionConcept namedFirst =
        new QuestionRevisionConcept(first, false, "A", null, null, null, null);
    QuestionRevisionConcept namedSecond =
        new QuestionRevisionConcept(second, false, "A", null, null, null, null);
    QuestionRevisionConcept unnamed =
        new QuestionRevisionConcept(first, false, null, null, null, null, null);
    assertThat(
            Mappers.getMapper(QuestionRevisionViewMapper.class)
                .toView(codec.decode(stored), List.of(unnamed, namedSecond, main, namedFirst))
                .conceptMappings())
        .containsExactly(main, namedFirst, namedSecond, unnamed);
  }

  @Test
  void realPreTm48RowIsBackfilledAndRemainsReadableAfterAllMigrations() throws Exception {
    // Schema evolution must be seeded before current JPA entities/tables exist.
    try (PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")) {
      postgres.start();
      Flyway.configure()
          .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
          .target("202610060001")
          .load()
          .migrate();
      try (Connection connection =
              DriverManager.getConnection(
                  postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
          Statement statement = connection.createStatement()) {
        statement.executeUpdate(
            "INSERT INTO identity.accounts(id,email,password_hash) VALUES ('10000000-0000-4000-8000-000000000003','snapshot-backfill@example.test','test-fixture-no-credential')");
        statement.executeUpdate(
            "INSERT INTO organization.workspaces(id,name,type) VALUES ('10000000-0000-4000-8000-000000000002','Backfill fixture','PERSONAL')");
        statement.executeUpdate(
            "INSERT INTO questionbank.questions(id,workspace_id,author_id,content,question_type,subject,expected_time_seconds,cognitive_level,lifecycle,visibility,source,source_document,source_version,source_page,version,created_at,updated_at) VALUES ('10000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000002','10000000-0000-4000-8000-000000000003','Giá trị nào đúng?','MULTIPLE_CHOICE','Toán',60,'VAN_DUNG','READY','PRIVATE','Legacy source','Legacy document','source-v3',2,7,'2026-10-01T00:00:00Z','2026-10-02T00:00:00Z')");
        statement.executeUpdate(
            "INSERT INTO questionbank.question_answer_items(question_id,sort_order,item_key,content,is_correct) VALUES ('10000000-0000-4000-8000-000000000001',0,'A','1',true),('10000000-0000-4000-8000-000000000001',1,'B','2',false),('10000000-0000-4000-8000-000000000001',2,'C','3',false),('10000000-0000-4000-8000-000000000001',3,'D','4',false)");
        statement.executeUpdate(
            "INSERT INTO questionbank.question_concepts(question_id,concept) VALUES ('10000000-0000-4000-8000-000000000001','Đại số')");
      }
      Flyway latest =
          Flyway.configure()
              .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
              .load();
      latest.migrate();
      assertThat(latest.validateWithResult().validationSuccessful).isTrue();
      try (Connection connection =
              DriverManager.getConnection(
                  postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
          Statement statement = connection.createStatement();
          ResultSet rows =
              statement.executeQuery(
                  "SELECT snapshot::text FROM questionbank.question_revisions WHERE question_id='10000000-0000-4000-8000-000000000001' AND version=7")) {
        assertThat(rows.next()).isTrue();
        String stored = rows.getString(1);
        assertThat(json.readTree(stored).has("schemaVersion")).isFalse();
        Question question = codec.decode(stored);
        assertGrading(question);
        assertThat(question.sourceVersion()).isEqualTo("source-v3");
        assertThat(question.sourcePage()).isEqualTo(2);
        assertThat(question.concepts()).containsExactly("Đại số");
        assertThat(json.readTree(codec.encode(question, Map.of())).path("schemaVersion").asInt())
            .isEqualTo(2);
      }
    }
  }

  private void assertGrading(Question question) {
    assertThat(question.type()).isEqualTo(QuestionType.MULTIPLE_CHOICE);
    assertThat(question.version()).isEqualTo(7);
    assertThat(QuestionGradingKey.from(question).answerItems().get(0).correct()).isTrue();
    assertThat(QuestionGradingKey.from(question).answerItems().get(1).correct()).isFalse();
    assertThat(AttemptQuestionContent.from(question).answerItems().get(0).content()).isEqualTo("1");
  }
}
