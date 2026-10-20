package com.ems.teachmate.questionbank.application.port.out;

import com.ems.teachmate.questionbank.application.query.QuestionDeletionRecord;

public interface QuestionDeletionStore {
  void append(QuestionDeletionRecord deletion);
}
