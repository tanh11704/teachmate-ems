package com.ems.teachmate.analytics.infrastructure.messaging;

import java.util.HashMap;
import java.util.Map;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
@ConditionalOnProperty(name = "teachmate.events.kafka.enabled", havingValue = "true")
class StudentTwinKafkaConfiguration {
  private static final Logger LOG = LoggerFactory.getLogger(StudentTwinKafkaConfiguration.class);

  @Bean
  ConcurrentKafkaListenerContainerFactory<Object, Object> studentTwinKafkaListenerContainerFactory(
      ConsumerFactory<Object, Object> consumerFactory) {
    Map<String, Object> properties = new HashMap<>(consumerFactory.getConfigurationProperties());
    properties.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
    properties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
    ConcurrentKafkaListenerContainerFactory<Object, Object> factory =
        new ConcurrentKafkaListenerContainerFactory<>();
    factory.setConsumerFactory(new DefaultKafkaConsumerFactory<>(properties));
    DefaultErrorHandler handler =
        new DefaultErrorHandler(
            (record, exception) ->
                LOG.warn(
                    "Invalid Student Twin event topic={} partition={} offset={}",
                    record.topic(),
                    record.partition(),
                    record.offset()),
            new FixedBackOff(5000L, FixedBackOff.UNLIMITED_ATTEMPTS));
    handler.setClassifications(Map.of(StudentTwinEventRejectedException.class, false), true);
    factory.setCommonErrorHandler(handler);
    factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
    return factory;
  }
}
