package com.ems.teachmate.moderation.application.port.out;

import java.util.UUID;

public interface ReportRateLimit {
  void acquire(UUID reporterId);
}
