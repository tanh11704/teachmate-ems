package com.ems.teachmate.moderation.application.service;

import static com.ems.teachmate.moderation.application.service.ModerationRequests.required;
import static com.ems.teachmate.moderation.application.service.ModerationRequests.text;

import com.ems.teachmate.moderation.application.command.SubmitReportCommand;
import com.ems.teachmate.moderation.application.port.in.AbuseReportUseCase;
import com.ems.teachmate.moderation.application.port.out.*;
import com.ems.teachmate.moderation.application.query.ModerationViews.Receipt;
import com.ems.teachmate.moderation.domain.exception.*;
import com.ems.teachmate.moderation.domain.model.AbuseReport;
import com.ems.teachmate.moderation.domain.model.ModerationCase;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AbuseReportService implements AbuseReportUseCase {
  private final ModerationStore store;
  private final ModerationTargetDirectory directory;
  private final PlatformPermissionChecker permissions;
  private final ReportRateLimit rateLimit;
  private final Clock clock;

  public AbuseReportService(
      ModerationStore store,
      ModerationTargetDirectory directory,
      PlatformPermissionChecker permissions,
      ReportRateLimit rateLimit,
      Clock clock) {
    this.store = store;
    this.directory = directory;
    this.permissions = permissions;
    this.rateLimit = rateLimit;
    this.clock = clock;
  }

  @Override
  @Transactional
  public Receipt submit(SubmitReportCommand command) {
    if (!permissions.canReport(command.reporterId())) {
      throw new ModerationAccessDeniedException();
    }
    required(command.targetType(), "/targetType");
    required(command.targetId(), "/targetId");
    required(command.category(), "/category");
    String description = text(command.description(), "/description", 1000, false);
    if (command.reporterId().equals(command.targetId())) {
      throw new SelfReportException();
    }
    if (!directory.targets(List.of(command.targetId())).containsKey(command.targetId())) {
      // Unknown IDs use the same quota to bound account probing. Duplicates are handled below.
      rateLimit.acquire(command.reporterId());
      throw new ModerationTargetNotFoundException();
    }

    Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    ModerationCase moderationCase =
        store.lockOrCreateOpenCase(command.targetType(), command.targetId(), now);
    AbuseReport report =
        new AbuseReport(
            UUID.randomUUID(),
            moderationCase.id(),
            command.reporterId(),
            command.category(),
            description,
            now);
    if (!store.addReport(report)) {
      throw new ReportDuplicateException();
    }
    rateLimit.acquire(command.reporterId());
    store.incrementReportCount(moderationCase.id());
    return new Receipt(report.id(), report.createdAt(), "RECEIVED");
  }
}
