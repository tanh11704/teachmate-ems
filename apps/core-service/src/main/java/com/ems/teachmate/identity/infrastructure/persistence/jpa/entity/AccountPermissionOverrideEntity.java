package com.ems.teachmate.identity.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.identity.domain.model.PermissionOverride.Effect;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "account_permission_overrides", schema = "identity")
@Getter
@Setter
@NoArgsConstructor
public class AccountPermissionOverrideEntity {
  @EmbeddedId AccountPermissionOverrideId id;

  @Enumerated(EnumType.STRING)
  Effect effect;

  public AccountPermissionOverrideEntity(
      UUID accountId, UUID workspaceId, String permissionCode, Effect effect) {
    this.id = new AccountPermissionOverrideId(accountId, workspaceId, permissionCode);
    this.effect = effect;
  }
}
