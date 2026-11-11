package com.ems.teachmate.questionbank.infrastructure.persistence.snapshot;

import com.ems.teachmate.questionbank.application.query.QuestionConceptLabel;
import com.ems.teachmate.questionbank.application.query.QuestionRevisionConcept;
import com.ems.teachmate.questionbank.domain.exception.UnsupportedQuestionSnapshotSchemaException;
import com.ems.teachmate.questionbank.domain.model.Question;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@Component
@RequiredArgsConstructor
public class QuestionSnapshotCodec {
  // Storage wire format must not inherit web ObjectMapper naming/date configuration.
  private final ObjectMapper json = JsonMapper.builder().build();
  private final QuestionSnapshotMapper mapper;

  public Question decode(String stored) {
    ObjectNode document = document(stored);
    return document.path("schemaVersion").intValue() == 1
        ? mapper.toDomain(json.treeToValue(document, QuestionSnapshotDocument.class))
        : mapper.toDomain(json.treeToValue(document, QuestionSnapshotDocumentV2.class));
  }

  public String encode(Question question, Map<UUID, QuestionConceptLabel> labels) {
    return json.writeValueAsString(mapper.toDocumentV2(question, labels));
  }

  public List<QuestionRevisionConcept> decodeConceptMappings(String stored) {
    ObjectNode document = document(stored);
    return document.path("schemaVersion").intValue() == 1
        ? List.of()
        : List.copyOf(
            mapper.toRevisionConcepts(
                json.treeToValue(document, QuestionSnapshotDocumentV2.class).conceptMappings()));
  }

  private ObjectNode document(String stored) {
    JsonNode tree = json.readTree(stored);
    // Legacy V0 is the exact pre-schemaVersion/backfill wire format, not the current domain class.
    if (!(tree instanceof ObjectNode document))
      throw new UnsupportedQuestionSnapshotSchemaException();
    JsonNode version = document.get("schemaVersion");
    if (version == null) document.put("schemaVersion", 1);
    else if (!version.isIntegralNumber()
        || !version.canConvertToInt()
        || (version.intValue() != 1 && version.intValue() != 2))
      throw new UnsupportedQuestionSnapshotSchemaException();
    if (document.path("schemaVersion").intValue() == 2)
      validateMappings(document.path("conceptMappings"));
    return document;
  }

  private void validateMappings(JsonNode mappings) {
    if (!mappings.isArray() || mappings.size() > Question.MAX_CONCEPT_MAPPINGS)
      throw new UnsupportedQuestionSnapshotSchemaException();
    Set<UUID> ids = new HashSet<>();
    int primaryCount = 0;
    for (JsonNode mapping : mappings) {
      if (!mapping.path("conceptId").isTextual() || !mapping.path("primary").isBoolean())
        throw new UnsupportedQuestionSnapshotSchemaException();
      UUID id;
      try {
        id = UUID.fromString(mapping.path("conceptId").asString());
      } catch (IllegalArgumentException exception) {
        throw new UnsupportedQuestionSnapshotSchemaException();
      }
      if (!ids.add(id) || (mapping.path("primary").asBoolean() && ++primaryCount > 1))
        throw new UnsupportedQuestionSnapshotSchemaException();
    }
  }
}
