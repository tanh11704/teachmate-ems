package com.ems.teachmate.questionbank.domain.exception;

public class UnsupportedQuestionSnapshotSchemaException extends RuntimeException {
  public UnsupportedQuestionSnapshotSchemaException() {
    super("Phiên bản dữ liệu snapshot chưa được hỗ trợ.");
  }
}
