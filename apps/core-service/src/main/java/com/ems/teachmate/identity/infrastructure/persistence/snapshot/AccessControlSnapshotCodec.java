package com.ems.teachmate.identity.infrastructure.persistence.snapshot;

import com.ems.teachmate.identity.domain.model.AccessControlSnapshot;
import com.fasterxml.jackson.annotation.JsonInclude;
import org.mapstruct.Named;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class AccessControlSnapshotCodec {
  private final JsonMapper json =
      JsonMapper.builder()
          .changeDefaultPropertyInclusion(
              value -> value.withValueInclusion(JsonInclude.Include.NON_NULL))
          .build();

  @Named("encodeSnapshot")
  public String encode(AccessControlSnapshot snapshot) {
    return snapshot == null ? null : json.writeValueAsString(snapshot);
  }

  @Named("decodeSnapshot")
  public AccessControlSnapshot decode(String value) {
    return value == null ? null : json.readValue(value, AccessControlSnapshot.class);
  }
}
