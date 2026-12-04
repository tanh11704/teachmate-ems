package com.ems.teachmate.moderation.presentation.controller;

import com.ems.teachmate.moderation.application.command.SubmitReportCommand;
import com.ems.teachmate.moderation.application.port.in.AbuseReportUseCase;
import com.ems.teachmate.moderation.application.query.ModerationViews.Receipt;
import com.ems.teachmate.moderation.domain.exception.InvalidModerationRequestException;
import com.ems.teachmate.moderation.domain.model.ModerationTargetType;
import com.ems.teachmate.moderation.domain.model.ReportCategory;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("${teachmate.api.prefix}/abuse-reports")
@PreAuthorize("isAuthenticated()")
public class AbuseReportController {
  private final AbuseReportUseCase reports;

  public AbuseReportController(AbuseReportUseCase reports) {
    this.reports = reports;
  }

  @PostMapping
  Receipt submitAbuseReport(@AuthenticationPrincipal Jwt jwt, @RequestBody ReportRequest body) {
    if (body.file() != null) {
      throw new InvalidModerationRequestException("/file", "Báo cáo chỉ hỗ trợ mô tả văn bản.");
    }
    return reports.submit(
        new SubmitReportCommand(
            UUID.fromString(jwt.getSubject()),
            body.accountTarget(),
            body.targetId(),
            body.category(),
            body.description()));
  }

  record ReportRequest(
      JsonNode targetType,
      UUID targetId,
      ReportCategory category,
      String description,
      JsonNode file) {
    ModerationTargetType accountTarget() {
      if (targetType == null
          || !targetType.isString()
          || !"ACCOUNT".equals(targetType.asString())) {
        throw new InvalidModerationRequestException(
            "/targetType", "Đối tượng báo cáo phải là tài khoản.");
      }
      return ModerationTargetType.ACCOUNT;
    }
  }
}
