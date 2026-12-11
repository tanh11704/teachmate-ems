package com.ems.teachmate.audit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ems.teachmate.audit.application.command.RecordAuditCommand;
import com.ems.teachmate.audit.application.port.out.AuditEntryStore;
import com.ems.teachmate.audit.application.port.out.CurrentCorrelation;
import com.ems.teachmate.audit.application.service.AuditTrailRecorderService;
import com.ems.teachmate.audit.domain.exception.InvalidAuditEntryException;
import com.ems.teachmate.audit.domain.model.AuditAction;
import com.ems.teachmate.audit.domain.model.AuditEntry;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.audit.domain.model.AuditTarget;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

class AuditTrailRecorderServiceTests {
  private final AuditEntryStore store = mock(AuditEntryStore.class);
  private final CurrentCorrelation correlation = mock(CurrentCorrelation.class);
  private final AuditTrailRecorderService service =
      new AuditTrailRecorderService(store, correlation);
  private final RecordAuditCommand command =
      new RecordAuditCommand(
          AuditSource.PLATFORM_ADMIN,
          "TENANT_LOCKED",
          UUID.randomUUID(),
          UUID.randomUUID(),
          "WORKSPACE",
          UUID.randomUUID().toString(),
          "lý do",
          Map.of("status", "ACTIVE"),
          Map.of("status", "LOCKED"),
          Instant.parse("2026-11-25T01:02:03.123456789Z"));

  @Test
  void recordsAllCommandFieldsWithCurrentCorrelationAndDistinctIds() {
    when(correlation.correlationId()).thenReturn("request-1");
    service.record(command);
    service.record(command);
    ArgumentCaptor<AuditEntry> captured = ArgumentCaptor.forClass(AuditEntry.class);
    verify(store, times(2)).append(captured.capture());
    List<AuditEntry> entries = captured.getAllValues();
    for (AuditEntry entry : entries) {
      assertThat(entry.id()).isNotNull();
      assertThat(entry)
          .isEqualTo(
              new AuditEntry(
                  entry.id(),
                  command.occurredAt().truncatedTo(ChronoUnit.MICROS),
                  command.source(),
                  new AuditAction(command.action()),
                  command.actorId(),
                  command.tenantId(),
                  new AuditTarget(command.targetType(), command.targetId()),
                  "request-1",
                  command.reason(),
                  command.previous(),
                  command.next()));
    }
    assertThat(entries.get(0).id()).isNotEqualTo(entries.get(1).id());
  }

  @Test
  void rejectsInvalidActionAndNullCommandWithoutAppending() {
    RecordAuditCommand invalid =
        new RecordAuditCommand(
            command.source(),
            "bad",
            command.actorId(),
            command.tenantId(),
            command.targetType(),
            command.targetId(),
            command.reason(),
            command.previous(),
            command.next(),
            command.occurredAt());
    assertThatThrownBy(() -> service.record(invalid))
        .isInstanceOfSatisfying(
            InvalidAuditEntryException.class,
            exception -> assertThat(exception.field()).isEqualTo("action"));
    assertThatThrownBy(() -> service.record(null)).isInstanceOf(IllegalArgumentException.class);
    verifyNoInteractions(store);
  }

  @Test
  void requiresAnExistingTransaction() throws NoSuchMethodException {
    Transactional annotation =
        AuditTrailRecorderService.class
            .getMethod("record", RecordAuditCommand.class)
            .getAnnotation(Transactional.class);
    assertThat(annotation).isNotNull();
    assertThat(annotation.propagation()).isEqualTo(Propagation.MANDATORY);
  }
}
