package com.ems.teachmate.assessment.infrastructure.persistence;

import com.ems.teachmate.assessment.domain.Diagnostic;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface DiagnosticMapper {
  Diagnostic toDomain(DiagnosticEntity entity);

  DiagnosticEntity toEntity(Diagnostic diagnostic);
}
