package com.ems.teachmate.questionbank.application.query;

import com.ems.teachmate.questionbank.domain.model.CognitiveLevel;
import java.util.UUID;

public record CandidateCriteria(UUID conceptId, CognitiveLevel cognitiveLevel) {}
