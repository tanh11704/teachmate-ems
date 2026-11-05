package com.ems.teachmate.organization.application.query;

import com.ems.teachmate.organization.domain.model.Organization;
import java.time.Instant;
import java.util.UUID;

public record OrganizationView(
    UUID id,
    String name,
    String slug,
    String description,
    String contactEmail,
    String phone,
    String website,
    String address,
    UUID logoMediaId,
    String logoUrl,
    Instant createdAt,
    Instant updatedAt) {
  public static OrganizationView from(Organization organization) {
    return new OrganizationView(
        organization.id(),
        organization.name(),
        organization.slug(),
        organization.description(),
        organization.contactEmail(),
        organization.phone(),
        organization.website(),
        organization.address(),
        organization.logoMediaId(),
        organization.logoMediaId() == null
            ? "/profile-defaults/organization-logo.svg"
            : "/api/v1/media/" + organization.logoMediaId() + "/content",
        organization.createdAt(),
        organization.updatedAt());
  }
}
