package com.ems.teachmate.events.infrastructure.outbox;

enum OutboxStatus {
  PENDING,
  PUBLISHED,
  DEAD_LETTERED
}
