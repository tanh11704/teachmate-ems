package com.ems.teachmate.notification.application.service;

import com.ems.teachmate.notification.application.port.in.ResultNotices;
import com.ems.teachmate.notification.application.port.out.NotificationStore;
import com.ems.teachmate.notification.domain.Notice;
import com.ems.teachmate.notification.domain.Notice.DeliveryStatus;
import com.ems.teachmate.notification.domain.NotificationType;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class ResultNoticeService implements ResultNotices {
  private final NotificationStore store;
  private final Clock clock;

  @Override
  public void scoreRevised(UUID workspaceId, UUID recipientId, UUID assignmentId, UUID dedupeId) {
    store.insert(
        new Notice(
            UUID.randomUUID(),
            dedupeId,
            workspaceId,
            recipientId,
            assignmentId,
            clock.instant().truncatedTo(ChronoUnit.MICROS),
            null,
            DeliveryStatus.SKIPPED,
            0,
            NotificationType.RESULT,
            "Điểm bài làm đã được cập nhật",
            "Giáo viên đã chấm lại một câu hỏi trong bài làm của bạn. Mở trang kết quả để xem điểm mới."));
  }
}
