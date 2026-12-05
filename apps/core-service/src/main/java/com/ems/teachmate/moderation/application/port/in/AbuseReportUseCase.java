package com.ems.teachmate.moderation.application.port.in;

import com.ems.teachmate.moderation.application.command.SubmitReportCommand;
import com.ems.teachmate.moderation.application.query.ModerationViews.Receipt;

public interface AbuseReportUseCase {
  Receipt submit(SubmitReportCommand command);
}
