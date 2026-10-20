package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.questionbank.application.port.out.QuestionDeletionStore;
import com.ems.teachmate.questionbank.application.query.QuestionDeletionRecord;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.mapper.QuestionDeletionMapper;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository.JpaQuestionDeletionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaQuestionDeletionStore implements QuestionDeletionStore {
  private final JpaQuestionDeletionRepository repository;
  private final QuestionDeletionMapper mapper;

  public void append(QuestionDeletionRecord deletion) {
    repository.saveAndFlush(mapper.toEntity(deletion));
  }
}
