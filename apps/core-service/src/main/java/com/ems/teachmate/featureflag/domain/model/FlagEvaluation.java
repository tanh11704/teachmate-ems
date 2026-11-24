package com.ems.teachmate.featureflag.domain.model;

public record FlagEvaluation(
    String key, boolean enabled, EvaluationSource source, FlagEnvironment environment) {}
