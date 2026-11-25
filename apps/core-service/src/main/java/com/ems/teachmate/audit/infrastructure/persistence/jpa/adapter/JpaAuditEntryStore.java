package com.ems.teachmate.audit.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.audit.application.port.out.AuditEntryStore;
import com.ems.teachmate.audit.domain.model.AuditEntry;
import com.ems.teachmate.audit.infrastructure.persistence.jpa.mapper.AuditEntryPersistenceMapper;
import com.ems.teachmate.audit.infrastructure.persistence.jpa.repository.JpaAuditEntryRepository;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
public class JpaAuditEntryStore implements AuditEntryStore {
  private final JpaAuditEntryRepository repository;
  private final AuditEntryPersistenceMapper mapper;
  private final ObjectMapper json;

  public JpaAuditEntryStore(
      JpaAuditEntryRepository repository, AuditEntryPersistenceMapper mapper, ObjectMapper json) {
    this.repository = repository;
    this.mapper = mapper;
    this.json = json;
  }

  @Override
  public void append(AuditEntry entry) {
    repository.saveAndFlush(mapper.toEntity(entry, json));
  }
}
