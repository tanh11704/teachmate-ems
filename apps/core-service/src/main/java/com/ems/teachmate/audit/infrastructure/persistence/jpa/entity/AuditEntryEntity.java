package com.ems.teachmate.audit.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.audit.domain.model.AuditSource;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;

@Immutable
@Entity
@Table(name = "audit_trail", schema = "platform")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class AuditEntryEntity implements Persistable<UUID> {
  @Id private UUID id;
  private Instant occurredAt;

  @Enumerated(EnumType.STRING)
  private AuditSource source;

  private String action;
  private UUID actorAccountId;
  private UUID tenantId;
  private String targetType;
  private String targetId;
  private String correlationId;
  private String reason;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(columnDefinition = "jsonb")
  private String changes;

  @Override
  @Transient
  public boolean isNew() {
    return true;
  }
}
