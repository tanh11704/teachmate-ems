package com.ems.teachmate.notification.presentation;

import com.ems.teachmate.notification.application.port.in.Notifications;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("${teachmate.api.prefix}/moderation/me/notices")
@PreAuthorize("isAuthenticated()")
public class ModerationInboxController {
  private final Notifications notifications;

  @GetMapping
  Notifications.Inbox moderationInbox(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return notifications.moderationInbox(UUID.fromString(jwt.getSubject()), page, size);
  }

  @GetMapping("/{id}")
  Notifications.Item moderationNotice(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    return notifications.moderationNotice(UUID.fromString(jwt.getSubject()), id);
  }

  @PutMapping("/{id}/read")
  Notifications.Item markModerationNoticeRead(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    return notifications.markModerationNoticeRead(UUID.fromString(jwt.getSubject()), id);
  }
}
