package com.ems.teachmate.questionbank.domain.service;

import com.ems.teachmate.questionbank.domain.model.EmpiricalDifficulty;

public class QuestionDifficultyPolicyV1 {
  private final int minSampleSize;
  private final double hardUpperBound;
  private final double mediumUpperBound;

  public QuestionDifficultyPolicyV1(
      int minSampleSize, double hardUpperBound, double mediumUpperBound) {
    if (minSampleSize < 1
        || hardUpperBound < 0
        || mediumUpperBound > 1
        || hardUpperBound >= mediumUpperBound) {
      throw new IllegalArgumentException("Cấu hình chính sách độ khó câu hỏi không hợp lệ.");
    }
    this.minSampleSize = minSampleSize;
    this.hardUpperBound = hardUpperBound;
    this.mediumUpperBound = mediumUpperBound;
  }

  public EmpiricalDifficulty classify(long sampleSize, double correctRate) {
    if (sampleSize < minSampleSize) return EmpiricalDifficulty.INSUFFICIENT_DATA;
    if (correctRate < hardUpperBound) return EmpiricalDifficulty.HARD;
    if (correctRate <= mediumUpperBound) return EmpiricalDifficulty.MEDIUM;
    return EmpiricalDifficulty.EASY;
  }

  public int minSampleSize() {
    return minSampleSize;
  }

  public double hardUpperBound() {
    return hardUpperBound;
  }

  public double mediumUpperBound() {
    return mediumUpperBound;
  }
}
