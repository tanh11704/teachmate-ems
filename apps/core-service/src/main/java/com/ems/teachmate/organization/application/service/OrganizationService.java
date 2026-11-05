package com.ems.teachmate.organization.application.service;

import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.domain.model.Membership;
import com.ems.teachmate.identity.domain.model.MembershipStatus;
import com.ems.teachmate.organization.application.command.OrganizationProfileCommand;
import com.ems.teachmate.organization.application.port.in.OrganizationUseCase;
import com.ems.teachmate.organization.application.port.out.OrganizationStore;
import com.ems.teachmate.organization.application.query.OrganizationView;
import com.ems.teachmate.organization.domain.exception.OrganizationNotFoundException;
import com.ems.teachmate.organization.domain.exception.OrganizationSlugUnavailableException;
import com.ems.teachmate.organization.domain.model.Organization;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OrganizationService implements OrganizationUseCase {
  private final OrganizationStore organizations;
  private final MembershipStore memberships;

  @Override
  @Transactional
  public OrganizationView create(UUID accountId, OrganizationProfileCommand command) {
    Instant now = Instant.now(Clock.systemUTC());
    UUID id = UUID.randomUUID();
    OrganizationProfileCommand normalized = normalize(command);
    requireAvailableSlug(normalized.slug(), id);
    Organization organization =
        organizations.save(
            new Organization(
                id,
                normalized.name(),
                normalized.slug(),
                normalized.description(),
                normalized.contactEmail(),
                normalized.phone(),
                normalized.website(),
                normalized.address(),
                normalized.logoMediaId(),
                now,
                now));
    memberships.create(
        new Membership(
            UUID.randomUUID(), accountId, id, "ORG_OWNER", MembershipStatus.ACTIVE, now));
    return OrganizationView.from(organization);
  }

  @Override
  @Transactional(readOnly = true)
  public OrganizationView get(TenantContext tenant) {
    return OrganizationView.from(find(tenant.tenantId()));
  }

  @Override
  @Transactional
  public OrganizationView update(TenantContext tenant, OrganizationProfileCommand command) {
    Organization current = find(tenant.tenantId());
    OrganizationProfileCommand normalized = normalize(command);
    requireAvailableSlug(normalized.slug(), current.id());
    return OrganizationView.from(
        organizations.save(
            new Organization(
                current.id(),
                normalized.name(),
                normalized.slug(),
                normalized.description(),
                normalized.contactEmail(),
                normalized.phone(),
                normalized.website(),
                normalized.address(),
                normalized.logoMediaId(),
                current.createdAt(),
                Instant.now(Clock.systemUTC()))));
  }

  private Organization find(UUID id) {
    return organizations.findById(id).orElseThrow(OrganizationNotFoundException::new);
  }

  private void requireAvailableSlug(String slug, UUID excludedId) {
    if (organizations.slugExists(slug, excludedId))
      throw new OrganizationSlugUnavailableException();
  }

  private OrganizationProfileCommand normalize(OrganizationProfileCommand command) {
    return new OrganizationProfileCommand(
        command.name().trim(),
        command.slug().trim().toLowerCase(Locale.ROOT),
        nullable(command.description()),
        nullable(command.contactEmail()),
        nullable(command.phone()),
        nullable(command.website()),
        nullable(command.address()),
        command.logoMediaId());
  }

  private String nullable(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }
}
