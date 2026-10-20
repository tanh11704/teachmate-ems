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
  @Mapping(target = "schemaVersion", constant = "1")
  QuestionSnapshotDocument toDocument(Question question);

  @BeanMapping(ignoreUnmappedSourceProperties = "schemaVersion")
  Question toDomain(QuestionSnapshotDocument document);

  default String toStoredTimestamp(Instant value) {
    return value == null ? null : value.toString();
  }

  default Instant fromStoredTimestamp(String value) {
    return value == null ? null : Instant.parse(value);
  }
}
