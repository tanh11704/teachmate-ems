package com.ems.teachmate.moderation.domain.exception;

public class ModerationCaseNotFoundException extends RuntimeException {
  public ModerationCaseNotFoundException() {
    super("Không tìm thấy hồ sơ hoặc khiếu nại kiểm duyệt.");
  }
}
