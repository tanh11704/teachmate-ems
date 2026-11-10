package com.ems.teachmate.questionbank.infrastructure.persistence.snapshot;

import com.ems.teachmate.questionbank.domain.model.Question;
import java.time.Instant;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

@Mapper(
    componentModel = "spring",
    unmappedTargetPolicy = ReportingPolicy.ERROR,
    unmappedSourcePolicy = ReportingPolicy.ERROR)
public interface QuestionSnapshotMapper {
  // Frozen V1 has no concept mappings; revisions gain them with snapshot schema V2 (TM-45).
  @Mapping(target = "schemaVersion", constant = "1")
  @BeanMapping(ignoreUnmappedSourceProperties = "conceptMappings")
  QuestionSnapshotDocument toDocument(Question question);

  @BeanMapping(ignoreUnmappedSourceProperties = "schemaVersion")
  @Mapping(target = "conceptMappings", expression = "java(java.util.List.of())")
  Question toDomain(QuestionSnapshotDocument document);

  default String toStoredTimestamp(Instant value) {
    return value == null ? null : value.toString();
  }

  default Instant fromStoredTimestamp(String value) {
    return value == null ? null : Instant.parse(value);
  }
}
