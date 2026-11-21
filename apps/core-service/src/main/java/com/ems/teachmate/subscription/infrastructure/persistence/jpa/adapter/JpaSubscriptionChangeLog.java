package com.ems.teachmate.subscription.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.subscription.application.port.out.SubscriptionChangeLog;
import com.ems.teachmate.subscription.application.query.SubscriptionChangeView;
import com.ems.teachmate.subscription.domain.model.SubscriptionTransition;
import com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity.SubscriptionChangeEntity;
import com.ems.teachmate.subscription.infrastructure.persistence.jpa.repository.JpaSubscriptionChangeRepository;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
public class JpaSubscriptionChangeLog implements SubscriptionChangeLog {
  private final JpaSubscriptionChangeRepository repository;
  private final ObjectMapper json;

  public JpaSubscriptionChangeLog(JpaSubscriptionChangeRepository repository, ObjectMapper json) {
    this.repository = repository;
    this.json = json;
  }

  public void record(
      UUID subscriptionId,
      UUID workspaceId,
      UUID actor,
      SubscriptionTransition t,
      Map<String, Object> previous,
      Map<String, Object> next) {
    repository.saveAndFlush(
        new SubscriptionChangeEntity(
            UUID.randomUUID(),
            subscriptionId,
            workspaceId,
            actor,
            t.changeType(),
            t.fromStatus(),
            t.toStatus(),
            t.reason(),
            previous == null ? null : json.writeValueAsString(previous),
            json.writeValueAsString(next),
            t.at()));
  }

  public List<SubscriptionChangeView> findBySubscription(UUID subscriptionId) {
    return repository.findBySubscriptionIdOrderByChangedAtDescIdDesc(subscriptionId).stream()
        .map(
            e ->
                new SubscriptionChangeView(
                    e.getId(),
                    e.getActorAccountId(),
                    e.getChangeType(),
                    e.getFromStatus(),
                    e.getToStatus(),
                    e.getReason(),
                    snapshot(e.getPreviousValue()),
                    snapshot(e.getNewValue()),
                    e.getChangedAt()))
        .toList();
  }

  private Map<String, Object> snapshot(String value) {
    return value == null
        ? null
        : json.readValue(
            value, json.getTypeFactory().constructMapType(Map.class, String.class, Object.class));
  }
}
