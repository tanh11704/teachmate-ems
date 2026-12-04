package com.ems.teachmate.moderation.application.command;

import com.ems.teachmate.moderation.domain.model.ModerationTargetType;
import com.ems.teachmate.moderation.domain.model.ReportCategory;
import java.util.UUID;

public record SubmitReportCommand(
    UUID reporterId,
    ModerationTargetType targetType,
    UUID targetId,
    ReportCategory category,
    String description) {}
