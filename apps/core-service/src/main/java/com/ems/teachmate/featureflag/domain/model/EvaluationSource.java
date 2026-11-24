package com.ems.teachmate.featureflag.domain.model;

public enum EvaluationSource {
  TENANT_RULE,
  ENVIRONMENT_RULE,
  DEFAULT_OFF,
  FAIL_SAFE
}
