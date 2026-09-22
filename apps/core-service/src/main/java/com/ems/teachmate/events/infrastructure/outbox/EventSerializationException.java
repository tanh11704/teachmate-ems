package com.ems.teachmate.events.infrastructure.outbox;

class EventSerializationException extends RuntimeException {
  EventSerializationException(Throwable cause) {
    super("Không thể tuần tự hóa domain event để ghi vào outbox.", cause);
  }
}
