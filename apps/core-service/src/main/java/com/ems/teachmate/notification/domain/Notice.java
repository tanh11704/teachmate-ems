package com.ems.teachmate.notification.domain;

import java.time.Instant;
import java.util.UUID;

public record Notice(
    UUID id,
    UUID eventId,
    UUID workspaceId,
    UUID recipientId,
    UUID assignmentId,
    Instant createdAt,
    Instant readAt,
    DeliveryStatus emailStatus,
    int attempts,
    NotificationType kind,
    String title,
    String body) {
  public Notice(
      UUID id,
      UUID eventId,
      UUID workspaceId,
      UUID recipientId,
      UUID assignmentId,
      Instant createdAt,
      Instant readAt,
      DeliveryStatus emailStatus,
      int attempts) {
    this(
        id,
        eventId,
        workspaceId,
        recipientId,
        assignmentId,
        createdAt,
        readAt,
        emailStatus,
        attempts,
        NotificationType.ASSIGNMENT,
        TITLE,
        BODY);
  }

  public enum DeliveryStatus {
    SKIPPED,
    PENDING,
    SENT,
    FAILED
  }

  public static final String TITLE = "Bạn có bài được giao";
  public static final String BODY =
      "Giáo viên đã giao một bài mới cho bạn. Thông báo này không chứa nội dung đề hoặc đáp án.";
}
