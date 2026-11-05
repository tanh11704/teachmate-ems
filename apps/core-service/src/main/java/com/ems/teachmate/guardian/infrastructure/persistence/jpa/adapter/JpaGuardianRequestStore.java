package com.ems.teachmate.guardian.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.guardian.application.port.out.GuardianRequestStore;
import jakarta.persistence.EntityManager;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
@RequiredArgsConstructor
class JpaGuardianRequestStore implements GuardianRequestStore {
  private final EntityManager entityManager;
  private final ObjectMapper json;

  public Optional<Receipt> lockAndFind(UUID actor, UUID workspace, String operation, String key) {
    String lock = actor + ":" + workspace + ":" + operation + ":" + key;
    entityManager
        .createNativeQuery("select pg_advisory_xact_lock(hashtextextended(:lock, 36))")
        .setParameter("lock", lock)
        .getSingleResult();
    List<?> rows =
        entityManager
            .createNativeQuery(
                "select response_json from guardian.request_receipts where actor_account_id=:actor and workspace_id=:workspace and operation=:operation and request_key=:key",
                String.class)
            .setParameter("actor", actor)
            .setParameter("workspace", workspace)
            .setParameter("operation", operation)
            .setParameter("key", key)
            .getResultList();
    return rows.isEmpty()
        ? Optional.empty()
        : Optional.of(json.readValue((String) rows.getFirst(), Receipt.class));
  }

  public void save(UUID actor, UUID workspace, String operation, String key, Receipt receipt) {
    entityManager
        .createNativeQuery(
            "insert into guardian.request_receipts(actor_account_id,workspace_id,operation,request_key,response_json) values (:actor,:workspace,:operation,:key,:response)")
        .setParameter("actor", actor)
        .setParameter("workspace", workspace)
        .setParameter("operation", operation)
        .setParameter("key", key)
        .setParameter("response", json.writeValueAsString(receipt))
        .executeUpdate();
  }
}
