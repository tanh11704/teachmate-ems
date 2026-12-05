package com.ems.teachmate.moderation.application.query;

import com.ems.teachmate.moderation.domain.model.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ModerationViews {
  private ModerationViews() {}

  public record Cursor(Instant time, UUID id) {}

  public record Page<T>(List<T> items, Cursor next) {
    public static <T> Page<T> from(
        List<T> rows, int limit, java.util.function.Function<T, Cursor> position) {
      List<T> items = rows.stream().limit(limit).toList();
      return new Page<>(items, rows.size() > limit ? position.apply(items.getLast()) : null);
    }
  }

  public record Target(UUID id, String displayName, String status) {}

  public record CaseItem(
      UUID id,
      ModerationTargetType targetType,
      Target target,
      CaseStatus status,
      int reportCount,
      ReportCategory topCategory,
      Instant openedAt,
      Instant resolvedAt,
      int version) {}

  public record CaseDetail(
      UUID id,
      ModerationTargetType targetType,
      Target target,
      CaseStatus status,
      int reportCount,
      Instant openedAt,
      Instant resolvedAt,
      int version,
      List<Evidence> reports,
      List<Decision> decisions,
      List<AdminAppeal> appeals) {}

  public record Evidence(ReportCategory category, String description, Instant createdAt) {}

  public record Moderator(UUID id, String email) {}

  public record Decision(
      UUID id,
      ModerationAction action,
      String reason,
      Moderator moderator,
      Instant decidedAt,
      UUID appealId) {}

  public record Receipt(UUID id, Instant createdAt, String status) {}

  public record AdminAppeal(
      UUID id,
      UUID caseId,
      UUID decisionId,
      ModerationAction action,
      Target target,
      String statement,
      AppealStatus status,
      Moderator resolver,
      String resolutionReason,
      Instant createdAt,
      Instant resolvedAt) {}

  public record MyDecision(
      UUID id,
      ModerationAction action,
      String reason,
      Instant decidedAt,
      Instant appealDeadline,
      MyAppeal appeal) {}

  public record MyAppeal(UUID id, AppealStatus status, Instant createdAt, Instant resolvedAt) {}
}
