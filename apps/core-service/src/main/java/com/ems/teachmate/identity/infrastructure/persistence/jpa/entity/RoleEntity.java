package com.ems.teachmate.identity.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.identity.domain.model.Portal;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "roles", schema = "identity")
@Getter
@Setter
@NoArgsConstructor
public class RoleEntity {
  @Id
  @Column(length = 32)
  String code;

  @Column(nullable = false, length = 120)
  String name;

  @Column(nullable = false, length = 500)
  String description;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  Portal portal;

  @Column(name = "system_role", nullable = false)
  boolean systemRole;
}
