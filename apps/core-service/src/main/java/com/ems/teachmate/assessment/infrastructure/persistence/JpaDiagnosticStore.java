package com.ems.teachmate.assessment.infrastructure.persistence;

import com.ems.teachmate.assessment.application.port.out.DiagnosticStore;
import com.ems.teachmate.assessment.domain.Diagnostic;
import java.sql.PreparedStatement;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class JpaDiagnosticStore implements DiagnosticStore {
  private final DiagnosticRepository repository;
  private final DiagnosticMapper mapper;
  private final org.springframework.jdbc.core.JdbcTemplate jdbc;

  public JpaDiagnosticStore(
      DiagnosticRepository repository,
      DiagnosticMapper mapper,
      org.springframework.jdbc.core.JdbcTemplate jdbc) {
    this.repository = repository;
    this.mapper = mapper;
    this.jdbc = jdbc;
  }

  public void lockCreation(UUID id) {
    jdbc.execute(
        (org.springframework.jdbc.core.ConnectionCallback<Void>)
            connection -> {
              try (PreparedStatement statement =
                  connection.prepareStatement("SELECT pg_advisory_xact_lock(?)")) {
                statement.setLong(1, id.getMostSignificantBits() ^ id.getLeastSignificantBits());
                statement.execute();
              }
              return null;
            });
  }

  public Diagnostic save(Diagnostic diagnostic) {
    return mapper.toDomain(repository.save(mapper.toEntity(diagnostic)));
  }

  public Optional<Diagnostic> findForUpdate(UUID workspaceId, UUID id) {
    return repository.findByWorkspaceIdAndId(workspaceId, id).map(mapper::toDomain);
  }

  public List<Diagnostic> findAll(UUID workspaceId, UUID studentId) {
    return (studentId == null
            ? repository.findByWorkspaceIdOrderByCreatedAtDesc(workspaceId)
            : repository.findByWorkspaceIdAndStudentIdOrderByCreatedAtDesc(workspaceId, studentId))
        .stream().map(mapper::toDomain).toList();
  }
}
