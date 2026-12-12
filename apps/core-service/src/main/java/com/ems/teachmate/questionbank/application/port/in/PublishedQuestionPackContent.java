package com.ems.teachmate.questionbank.application.port.in;

import com.ems.teachmate.questionbank.domain.model.Question;
import java.util.List;
import java.util.UUID;

/** Internal port. Marketplace must authorize the listing and any full read before calling. */
public interface PublishedQuestionPackContent {
  List<Question> firstQuestions(UUID platformWorkspaceId, UUID packId, int packVersion, int limit);
}
