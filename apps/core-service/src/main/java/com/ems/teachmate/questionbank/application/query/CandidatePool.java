package com.ems.teachmate.questionbank.application.query;

import java.util.List;

public record CandidatePool(
    CandidateCriteria criteria, List<QuestionVersionRef> questions, boolean truncated) {
  public CandidatePool {
    questions = List.copyOf(questions);
  }
}
