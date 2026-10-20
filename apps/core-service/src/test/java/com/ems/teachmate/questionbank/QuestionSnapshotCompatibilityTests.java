package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.questionbank.application.query.AttemptQuestionContent;
import com.ems.teachmate.questionbank.application.query.QuestionGradingKey;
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
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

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
    assertThat(codec.decode(codec.encode(question))).isEqualTo(question);
    assertThat(json.readTree(codec.encode(question))).isEqualTo(json.readTree(stored));
    assertThat(json.readTree(codec.encode(question)).path("schemaVersion").asInt()).isEqualTo(1);
    assertThat(
            json.valueToTree(Mappers.getMapper(QuestionRevisionViewMapper.class).toView(question))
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
        assertThat(json.readTree(codec.encode(question)).path("schemaVersion").asInt())
            .isEqualTo(1);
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
