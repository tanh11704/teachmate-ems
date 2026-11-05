package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.questionbank.domain.model.EmpiricalDifficulty;
import com.ems.teachmate.questionbank.domain.service.QuestionDifficultyPolicyV1;
import org.junit.jupiter.api.Test;

class QuestionDifficultyPolicyV1Tests {
  private final QuestionDifficultyPolicyV1 policy = new QuestionDifficultyPolicyV1(30, 0.40, 0.70);

  @Test
  void requiresThirtyEligibleSamplesBeforeClassification() {
    assertThat(policy.classify(29, 0.10)).isEqualTo(EmpiricalDifficulty.INSUFFICIENT_DATA);
  }

  @Test
  void appliesInclusiveMvpBoundariesExactly() {
    assertThat(policy.classify(30, 0.3999)).isEqualTo(EmpiricalDifficulty.HARD);
    assertThat(policy.classify(30, 0.40)).isEqualTo(EmpiricalDifficulty.MEDIUM);
    assertThat(policy.classify(30, 0.70)).isEqualTo(EmpiricalDifficulty.MEDIUM);
    assertThat(policy.classify(30, 0.7001)).isEqualTo(EmpiricalDifficulty.EASY);
  }
}
