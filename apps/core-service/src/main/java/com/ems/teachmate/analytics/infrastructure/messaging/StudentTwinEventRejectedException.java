package com.ems.teachmate.analytics.infrastructure.messaging;

/** Omits the raw event and parsing exception from logs. */
public class StudentTwinEventRejectedException extends RuntimeException {
  public StudentTwinEventRejectedException() {
    super("Sự kiện điểm bài làm không hợp lệ.");
  }
}
