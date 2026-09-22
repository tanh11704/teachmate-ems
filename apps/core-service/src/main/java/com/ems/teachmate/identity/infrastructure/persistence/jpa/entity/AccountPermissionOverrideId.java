package com.ems.teachmate.identity.infrastructure.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor
@AllArgsConstructor
public class AccountPermissionOverrideId implements Serializable {
  @Column(name = "account_id")
  UUID accountId;

  @Column(name = "workspace_id")
  UUID workspaceId;

  @Column(name = "permission_code", length = 80)
  String permissionCode;
}
