package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.questionbank.application.query.QuestionConceptLabel;
import com.ems.teachmate.questionbank.application.query.QuestionRevisionConcept;
import com.ems.teachmate.questionbank.domain.exception.UnsupportedQuestionSnapshotSchemaException;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionConceptMapping;
import com.ems.teachmate.questionbank.infrastructure.persistence.snapshot.QuestionSnapshotCodec;
import com.ems.teachmate.questionbank.infrastructure.persistence.snapshot.QuestionSnapshotMapper;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class QuestionSnapshotV2Tests {
  private final QuestionSnapshotCodec codec =
      new QuestionSnapshotCodec(Mappers.getMapper(QuestionSnapshotMapper.class));
  private final ObjectMapper json = JsonMapper.builder().build();
  private final UUID first = UUID.fromString("20000000-0000-4000-8000-000000000001");
  private final UUID second = UUID.fromString("20000000-0000-4000-8000-000000000002");
  private final UUID hidden = UUID.fromString("20000000-0000-4000-8000-000000000003");

  @Test
  void goldenV2PreservesDomainMappingsAndCapturedLabelsIncludingNulls() throws Exception {
    String stored = fixture("v2-mcq.json");
    Question question = codec.decode(stored);
    assertThat(question.conceptMappings())
        .containsExactly(
            new QuestionConceptMapping(first, true),
            new QuestionConceptMapping(second, false),
            new QuestionConceptMapping(hidden, false));
    assertThat(question.concepts()).containsExactly("Legacy tag");
    assertThat(codec.decodeConceptMappings(stored))
        .containsExactly(
            new QuestionRevisionConcept(
                first, true, "Derivative", "Math", "Functions", "Differentiation", "WORKSPACE"),
            new QuestionRevisionConcept(
                second, false, "Limit", "Math", "Functions", "Limits", "PLATFORM"),
            new QuestionRevisionConcept(hidden, false, null, null, null, null, null));
    String encoded =
        codec.encode(
            question,
            Map.of(
                first,
                    new QuestionConceptLabel(
                        "Derivative", "Math", "Functions", "Differentiation", false, true),
                second,
                    new QuestionConceptLabel("Limit", "Math", "Functions", "Limits", true, false)));
    assertThat(json.readTree(encoded)).isEqualTo(json.readTree(stored));
    assertThat(json.readTree(encoded).path("schemaVersion").asInt()).isEqualTo(2);
    assertThat(json.readTree(encoded).path("conceptMappings").get(2).path("name").isNull())
        .isTrue();
    assertThat(codec.decode(encoded)).isEqualTo(question);
  }

  @Test
  void legacyDocumentsHaveNoCapturedMappingsAndCanBeWrittenAsV2() throws Exception {
    String v1 = fixture("v1-mcq.json");
    for (String stored : new String[] {v1, v1.replace("\"schemaVersion\": 1,", "")}) {
      Question question = codec.decode(stored);
      assertThat(question.conceptMappings()).isEmpty();
      assertThat(codec.decodeConceptMappings(stored)).isEmpty();
      String v2 = codec.encode(question, Map.of());
      assertThat(json.readTree(v2).path("schemaVersion").asInt()).isEqualTo(2);
      assertThat(codec.decode(v2)).isEqualTo(question);
      assertThat(codec.decodeConceptMappings(v2)).isEmpty();
    }
  }

  @Test
  void unknownSchemaFailsClosedForBothReadPaths() throws Exception {
    String unknown = fixture("v2-mcq.json").replace("\"schemaVersion\": 2", "\"schemaVersion\": 3");
    assertThatThrownBy(() -> codec.decode(unknown))
        .isInstanceOf(UnsupportedQuestionSnapshotSchemaException.class);
    assertThatThrownBy(() -> codec.decodeConceptMappings(unknown))
        .isInstanceOf(UnsupportedQuestionSnapshotSchemaException.class);
  }

  private String fixture(String name) throws Exception {
    try (InputStream stream = getClass().getResourceAsStream("/question-snapshots/" + name)) {
      return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
