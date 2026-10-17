package com.ems.teachmate.assessment.infrastructure.persistence;

import com.ems.teachmate.assessment.domain.Diagnostic;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "diagnostics", schema = "assessment")
@Getter
@Setter
@NoArgsConstructor
public class DiagnosticEntity {
  @Id private UUID id;
  private UUID workspaceId;
  private UUID classroomId;
  private UUID scopeConfirmedBy;
  private Instant scopeConfirmedAt;
  private UUID studentId;
  private String studentEmail;
  private UUID teacherId;
  private String subject;

  @JdbcTypeCode(SqlTypes.JSON)
  private List<String> concepts;

  @JdbcTypeCode(SqlTypes.JSON)
  private List<Diagnostic.Item> items;

  @JdbcTypeCode(SqlTypes.JSON)
  private Map<UUID, String> answers;

  private Instant createdAt;
  private Instant completedAt;
}
