package com.ems.teachmate.moderation.domain.exception;

public class AppealNotAllowedException extends RuntimeException {
  private final boolean windowClosed;

  public AppealNotAllowedException() {
    this(false);
  }

  public AppealNotAllowedException(boolean windowClosed) {
    super(windowClosed ? "Đã hết thời hạn khiếu nại." : "Bạn không thể khiếu nại quyết định này.");
    this.windowClosed = windowClosed;
  }

  public boolean windowClosed() {
    return windowClosed;
  }
}
