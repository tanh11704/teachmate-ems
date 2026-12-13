package com.ems.teachmate.questionbank.application.port.out;

import com.ems.teachmate.questionbank.application.query.QuestionVersionRef;
import java.util.UUID;

/** Aggregate facts supplied by the context that owns attempt snapshots. */
public interface QuestionUsageFacts {
  Counts count(UUID workspaceId, QuestionVersionRef version);

  record Counts(long exposureCount, long answeredCount) {}
}
