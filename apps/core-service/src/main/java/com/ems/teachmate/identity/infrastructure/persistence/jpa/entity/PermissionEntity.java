package com.ems.teachmate.identity.infrastructure.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "permissions", schema = "identity")
@Getter
@Setter
@NoArgsConstructor
public class PermissionEntity {
  @Id
  @Column(length = 80)
  String code;

  @Column(nullable = false, length = 120)
  String name;

  @Column(nullable = false, length = 500)
  String description;
}
