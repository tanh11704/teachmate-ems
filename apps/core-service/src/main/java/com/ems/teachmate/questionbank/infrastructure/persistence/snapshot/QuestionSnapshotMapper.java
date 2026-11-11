package com.ems.teachmate.questionbank.infrastructure.persistence.snapshot;

import com.ems.teachmate.questionbank.application.query.QuestionConceptLabel;
import com.ems.teachmate.questionbank.application.query.QuestionRevisionConcept;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionConceptMapping;
import com.ems.teachmate.questionbank.infrastructure.persistence.snapshot.QuestionSnapshotDocumentV2.ConceptMappingDocument;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.mapstruct.BeanMapping;
import org.mapstruct.Context;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

@Mapper(
    componentModel = "spring",
    unmappedTargetPolicy = ReportingPolicy.ERROR,
    unmappedSourcePolicy = ReportingPolicy.ERROR)
public interface QuestionSnapshotMapper {
  // Keep the V1 writer until the history recorder switches to V2 in TM-45 slice 3B.2.
  @Mapping(target = "schemaVersion", constant = "1")
  @BeanMapping(ignoreUnmappedSourceProperties = "conceptMappings")
  QuestionSnapshotDocument toDocument(Question question);

  @BeanMapping(ignoreUnmappedSourceProperties = "schemaVersion")
  @Mapping(target = "conceptMappings", expression = "java(java.util.List.of())")
  Question toDomain(QuestionSnapshotDocument document);

  @Mapping(target = "schemaVersion", constant = "2")
  QuestionSnapshotDocumentV2 toDocumentV2(
      Question question, @Context Map<UUID, QuestionConceptLabel> labels);

  @BeanMapping(ignoreUnmappedSourceProperties = "schemaVersion")
  Question toDomain(QuestionSnapshotDocumentV2 document);

  default ConceptMappingDocument toConceptDocument(
      QuestionConceptMapping mapping, @Context Map<UUID, QuestionConceptLabel> labels) {
    return toConceptDocument(mapping, labels.get(mapping.conceptId()));
  }

  @BeanMapping(ignoreUnmappedSourceProperties = {"platform", "selectable"})
  @Mapping(
      target = "source",
      expression = "java(label == null ? null : label.platform() ? \"PLATFORM\" : \"WORKSPACE\")")
  ConceptMappingDocument toConceptDocument(
      QuestionConceptMapping mapping, QuestionConceptLabel label);

  @BeanMapping(
      ignoreUnmappedSourceProperties = {
        "name",
        "subjectName",
        "chapterName",
        "lessonName",
        "source"
      })
  QuestionConceptMapping toDomain(ConceptMappingDocument document);

  List<QuestionRevisionConcept> toRevisionConcepts(List<ConceptMappingDocument> documents);

  default String toStoredTimestamp(Instant value) {
    return value == null ? null : value.toString();
  }

  default Instant fromStoredTimestamp(String value) {
    return value == null ? null : Instant.parse(value);
  }
}
