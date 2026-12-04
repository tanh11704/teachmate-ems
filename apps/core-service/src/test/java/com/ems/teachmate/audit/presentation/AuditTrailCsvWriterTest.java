package com.ems.teachmate.audit.presentation;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.audit.application.query.AuditTimelineItem;
import com.ems.teachmate.audit.application.query.AuditTrailRecord;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.audit.presentation.controller.AuditTrailCsvWriter;
import com.ems.teachmate.events.application.port.out.DomainEventTrace;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AuditTrailCsvWriterTest {
  private static final Instant AT = Instant.parse("2026-11-29T12:00:00Z");
  private static final UUID ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
  private static final String HEADER =
      "occurredAt,kind,source,action,actorId,tenantId,targetType,targetId,correlationId,deliveryStatus";
  private final AuditTrailCsvWriter writer = new AuditTrailCsvWriter();

  @Test
  void exportsOnlyAllowedColumnsWithCrLfAndEmptyCells() {
    DomainEventTrace event =
        new DomainEventTrace(ID, "test.event", ID, ID, null, "FAILED", 2, AT, null);
    String csv = csv(List.of(change("ref"), new AuditTimelineItem.Event(event)));
    assertThat(csv)
        .isEqualTo(
            HEADER
                + "\r\n"
                + AT
                + ",ACTION,PLATFORM_ADMIN,TENANT_LOCKED,"
                + ID
                + ",,WORKSPACE,"
                + ID
                + ",ref,\r\n"
                + AT
                + ",EVENT,,test.event,,"
                + ID
                + ",,"
                + ID
                + ",,FAILED\r\n");
    assertThat(csv).doesNotContain("private@example.test", "private reason", "ACTIVE", "SUSPENDED");
    assertThat(csv(List.of())).isEqualTo(HEADER + "\r\n");
  }

  @ParameterizedTest
  @ValueSource(strings = {"=formula", "+formula", "-formula", "@formula", "\tformula", "\rformula"})
  void neutralizesSpreadsheetFormulaPrefixes(String input) {
    String escaped = "'" + input;
    if (input.startsWith("\r")) escaped = "\"" + escaped + "\"";
    assertThat(csv(List.of(change(input)))).endsWith("," + escaped + ",\r\n");
  }

  @Test
  void quotesDelimitersAndNewlinesAndPreservesUtf8() {
    assertThat(csv(List.of(change("ghi chú,\"mẫu\"\r\nnext\nline"))))
        .endsWith(",\"ghi chú,\"\"mẫu\"\"\r\nnext\nline\",\r\n");
  }

  private String csv(List<AuditTimelineItem> items) {
    return new String(writer.write(items), StandardCharsets.UTF_8);
  }

  private AuditTimelineItem.Change change(String correlationId) {
    AuditTrailRecord record =
        new AuditTrailRecord(
            ID,
            AT,
            AuditSource.PLATFORM_ADMIN,
            "TENANT_LOCKED",
            ID,
            null,
            "WORKSPACE",
            ID.toString(),
            correlationId,
            "private reason",
            Map.of("status", "ACTIVE"),
            Map.of("status", "SUSPENDED"));
    return new AuditTimelineItem.Change(record, "private@example.test");
  }
}
