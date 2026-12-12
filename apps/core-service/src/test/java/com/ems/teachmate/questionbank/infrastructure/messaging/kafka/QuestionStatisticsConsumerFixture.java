package com.ems.teachmate.questionbank.infrastructure.messaging.kafka;

import com.ems.teachmate.questionbank.application.port.in.QuestionStatisticsUseCase;
import tools.jackson.databind.ObjectMapper;

/** Passes the outbox wire payload to the real listener without starting a Kafka broker. */
public final class QuestionStatisticsConsumerFixture {
  private QuestionStatisticsConsumerFixture() {}

  public static void deliver(
      String message, ObjectMapper json, QuestionStatisticsUseCase statistics) {
    new QuestionStatisticsKafkaConsumer(json, statistics).consume(message);
  }
}
