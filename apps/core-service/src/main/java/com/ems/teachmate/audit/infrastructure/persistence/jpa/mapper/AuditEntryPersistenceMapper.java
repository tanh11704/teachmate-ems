package com.ems.teachmate.audit.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.audit.domain.model.AuditEntry;
import com.ems.teachmate.audit.infrastructure.persistence.jpa.entity.AuditEntryEntity;
import java.util.LinkedHashMap;
import java.util.Map;
import org.mapstruct.Context;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import tools.jackson.databind.ObjectMapper;

@Mapper(componentModel = "spring")
public interface AuditEntryPersistenceMapper {
  @Mapping(target = "action", expression = "java(entry.action().value())")
  @Mapping(target = "actorAccountId", source = "actorId")
  @Mapping(target = "targetType", source = "target.type")
  @Mapping(target = "targetId", source = "target.id")
  @Mapping(target = "changes", expression = "java(changes(entry, json))")
  AuditEntryEntity toEntity(AuditEntry entry, @Context ObjectMapper json);

  @Mapping(
      target = "action",
      expression = "java(new com.ems.teachmate.audit.domain.model.AuditAction(entity.getAction()))")
  @Mapping(target = "actorId", source = "actorAccountId")
  @Mapping(
      target = "target",
      expression =
          "java(new com.ems.teachmate.audit.domain.model.AuditTarget(entity.getTargetType(), entity.getTargetId()))")
  @Mapping(
      target = "previous",
      expression = "java(snapshot(entity.getChanges(), \"previous\", json))")
  @Mapping(target = "next", expression = "java(snapshot(entity.getChanges(), \"next\", json))")
  AuditEntry toDomain(AuditEntryEntity entity, @Context ObjectMapper json);

  default String changes(AuditEntry entry, ObjectMapper json) {
    Map<String, Object> changes = new LinkedHashMap<>();
    changes.put("previous", entry.previous());
    changes.put("next", entry.next());
    return json.writeValueAsString(changes);
  }

  default Map<String, Object> snapshot(String changes, String key, ObjectMapper json) {
    return json.convertValue(
        json.readTree(changes).get(key),
        json.getTypeFactory().constructMapType(Map.class, String.class, Object.class));
  }
}
