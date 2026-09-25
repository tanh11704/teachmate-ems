package com.ems.teachmate.organization.infrastructure.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "workspaces", schema = "organization")
@Getter
@Setter
@NoArgsConstructor
public class OrganizationEntity {
  @Id UUID id;

  @Column(nullable = false, length = 160)
  String name;

  @Column(nullable = false, unique = true, length = 80)
  String slug;

  @Column(nullable = false, length = 20, updatable = false)
  String type = "ORGANIZATION";

  @Column(length = 1000)
  String description;

  @Column(name = "contact_email", length = 254)
  String contactEmail;

  @Column(length = 32)
  String phone;

  @Column(length = 512)
  String website;

  @Column(length = 500)
  String address;

  @Column(name = "logo_media_id")
  UUID logoMediaId;

  @Column(name = "created_at", nullable = false)
  Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  Instant updatedAt;
}
