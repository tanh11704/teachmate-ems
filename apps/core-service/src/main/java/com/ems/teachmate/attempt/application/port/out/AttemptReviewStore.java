package com.ems.teachmate.attempt.application.port.out;

import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptReview;
import java.util.UUID;

public interface AttemptReviewStore {
  AttemptReview find(Attempt attempt);

  boolean lockInProgress(Attempt attempt);

  void setOpen(Attempt attempt, boolean open);

  void setFlag(Attempt attempt, UUID questionId, boolean flagged);
}
