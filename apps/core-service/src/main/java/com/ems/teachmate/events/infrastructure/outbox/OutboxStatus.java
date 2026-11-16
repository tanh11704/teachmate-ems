package com.ems.teachmate.events.infrastructure.outbox;

enum OutboxStatus {
  PENDING,
  FAILED,
  PUBLISHED,
  DEAD_LETTERED
}
