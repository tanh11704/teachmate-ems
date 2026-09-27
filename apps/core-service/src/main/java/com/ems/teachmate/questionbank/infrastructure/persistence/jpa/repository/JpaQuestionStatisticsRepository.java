package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionStatisticsEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaQuestionStatisticsRepository
    extends JpaRepository<QuestionStatisticsEntity, UUID> {}
