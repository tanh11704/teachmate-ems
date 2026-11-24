package com.ems.teachmate.subscription.domain.model;

/** Chức năng lõi dạy-học và thao tác học sinh không thuộc danh mục có thể khóa. */
public enum FeatureCode {
  QUESTION_IMPORT("Nhập câu hỏi từ file Word"),
  ASSESSMENT_BLUEPRINT("Sinh đề từ ma trận"),
  AI_CONCEPT_MAPPING("AI gợi ý gắn khái niệm");

  private final String displayName;

  FeatureCode(String displayName) {
    this.displayName = displayName;
  }

  public String displayName() {
    return displayName;
  }
}
