package com.ems.teachmate.identity.infrastructure.persistence.jpa.entity;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "role_permissions", schema = "identity")
@Getter
@Setter
@NoArgsConstructor
public class RolePermissionEntity {
  @EmbeddedId RolePermissionId id;

  public RolePermissionEntity(String roleCode, String permissionCode) {
    this.id = new RolePermissionId(roleCode, permissionCode);
  }
}
