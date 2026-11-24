package com.ems.teachmate.questionbank.application.port.out;

import com.ems.teachmate.questionbank.domain.model.CognitiveLevel;
import com.ems.teachmate.questionbank.domain.model.EmpiricalDifficulty;
import com.ems.teachmate.questionbank.domain.model.QuestionExposure;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionQuality;
import com.ems.teachmate.questionbank.domain.model.QuestionVisibility;
import java.util.UUID;

public record QuestionSearchCriteria(
    UUID workspaceId,
    UUID accountId,
    String query,
    String subject,
    String concept,
    UUID conceptId,
    EmpiricalDifficulty difficulty,
    CognitiveLevel cognitiveLevel,
    QuestionLifecycle lifecycle,
    QuestionQuality quality,
    QuestionExposure exposure,
    QuestionVisibility visibility,
    int page,
    int size) {}
