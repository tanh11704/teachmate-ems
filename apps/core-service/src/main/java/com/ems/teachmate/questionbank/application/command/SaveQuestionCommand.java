package com.ems.teachmate.questionbank.application.command;

import com.ems.teachmate.questionbank.domain.model.AnswerItem;
import com.ems.teachmate.questionbank.domain.model.CognitiveLevel;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.questionbank.domain.model.QuestionVisibility;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public record SaveQuestionCommand(
    TenantContext tenant,
    UUID questionId,
    String content,
    QuestionType type,
    List<AnswerItem> answerItems,
    String shortAnswer,
    Integer shortAnswerMaxLength,
    String gradingGuide,
    String subject,
    int expectedTimeSeconds,
    CognitiveLevel cognitiveLevel,
    QuestionLifecycle lifecycle,
    QuestionVisibility visibility,
    String source,
    String sourceDocument,
    String sourceVersion,
    String sourceExam,
    String importBatch,
    Integer sourcePage,
    Integer expectedVersion,
    List<String> concepts) {}
