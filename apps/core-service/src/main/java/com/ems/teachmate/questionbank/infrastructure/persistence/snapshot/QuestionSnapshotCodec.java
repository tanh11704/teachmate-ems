package com.ems.teachmate.questionbank.infrastructure.persistence.snapshot;

import com.ems.teachmate.questionbank.domain.exception.UnsupportedQuestionSnapshotSchemaException;
import com.ems.teachmate.questionbank.domain.model.Question;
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

  public String encode(Question question) {
    return json.writeValueAsString(mapper.toDocument(question));
  }

  public Question decode(String stored) {
    JsonNode tree = json.readTree(stored);
    // Legacy V0 is the exact pre-schemaVersion/backfill wire format, not the current domain class.
    if (!(tree instanceof ObjectNode document))
      throw new UnsupportedQuestionSnapshotSchemaException();
    JsonNode version = document.get("schemaVersion");
    if (version == null) document.put("schemaVersion", 1);
    else if (!version.isIntegralNumber() || !version.canConvertToInt() || version.intValue() != 1)
      throw new UnsupportedQuestionSnapshotSchemaException();
    return mapper.toDomain(json.treeToValue(document, QuestionSnapshotDocument.class));
  }
}
