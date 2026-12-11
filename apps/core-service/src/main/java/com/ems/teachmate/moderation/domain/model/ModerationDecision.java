package com.ems.teachmate.moderation.domain.model;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

public record ModerationDecision(
    UUID id,
    UUID caseId,
    UUID moderatorId,
    ModerationAction action,
    String reason,
    UUID appealId,
    UUID lockActionId,
    String correlationId,
    Instant decidedAt) {

  public boolean appealable() {
    return action != ModerationAction.DISMISS && action != ModerationAction.REVERSE;
  }

  public Instant appealDeadline() {
    return appealable() ? decidedAt.plus(14, ChronoUnit.DAYS) : null;
  }

  public String publicReason() {
    return switch (action) {
      case WARN -> "Bạn đã nhận cảnh cáo sau khi báo cáo về tài khoản được xem xét.";
      case HIDE_AVATAR ->
          "Ảnh đại diện của bạn đã được chuyển về ảnh mặc định sau khi xem xét báo cáo.";
      case LOCK -> "Tài khoản của bạn đã bị khóa sau khi xem xét báo cáo.";
      case REVERSE -> "Quyết định kiểm duyệt đã được đảo ngược sau khi xem xét khiếu nại.";
      case DISMISS -> "Hồ sơ kiểm duyệt đã được đóng.";
    };
  }
}
