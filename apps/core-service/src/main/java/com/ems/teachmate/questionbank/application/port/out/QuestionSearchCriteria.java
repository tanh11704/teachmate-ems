package com.ems.teachmate.questionbank.application.port.out;

import com.ems.teachmate.questionbank.domain.model.CognitiveLevel;
import com.ems.teachmate.questionbank.domain.model.EmpiricalDifficulty;
import com.ems.teachmate.questionbank.domain.model.QuestionExposure;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionQuality;
import java.util.UUID;

public record QuestionSearchCriteria(
    UUID workspaceId,
    String query,
    String subject,
    String concept,
    EmpiricalDifficulty difficulty,
    CognitiveLevel cognitiveLevel,
    QuestionLifecycle lifecycle,
    QuestionQuality quality,
    QuestionExposure exposure,
    int page,
    int size) {}
