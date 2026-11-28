package com.ems.teachmate.notification.infrastructure.messaging;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
@ConditionalOnProperty(name = "teachmate.events.kafka.enabled", havingValue = "true")
public class NotificationKafkaConfiguration {
  @Bean
  ConcurrentKafkaListenerContainerFactory<Object, Object> notificationKafkaListenerContainerFactory(
      ConsumerFactory<Object, Object> consumerFactory) {
    ConcurrentKafkaListenerContainerFactory<Object, Object> factory =
        new ConcurrentKafkaListenerContainerFactory<>();
    java.util.Map<String, Object> properties =
        new java.util.HashMap<>(consumerFactory.getConfigurationProperties());
    properties.put(
        org.apache.kafka.clients.consumer.ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
    properties.put(
        org.apache.kafka.clients.consumer.ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
    factory.setConsumerFactory(
        new org.springframework.kafka.core.DefaultKafkaConsumerFactory<>(properties));
    // Do not acknowledge a source event until every recipient has been durably inserted.
    DefaultErrorHandler handler =
        new DefaultErrorHandler(
            (record, exception) -> {
              throw new org.springframework.kafka.KafkaException(
                  "Không thể xử lý sự kiện thông báo.");
            },
            new FixedBackOff(5000L, FixedBackOff.UNLIMITED_ATTEMPTS));
    handler.setClassifications(java.util.Map.of(Exception.class, true), true);
    factory.setCommonErrorHandler(handler);
    factory
        .getContainerProperties()
        .setAckMode(org.springframework.kafka.listener.ContainerProperties.AckMode.RECORD);
    return factory;
  }
}
