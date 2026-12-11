package com.ems.teachmate.marketplace.application.service;

import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import com.ems.teachmate.marketplace.domain.model.PriceVersion;
import com.ems.teachmate.marketplace.domain.model.QuestionPackListing;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class QuestionPackPublishedEvents {
  private final DomainEventPublisher events;

  public void publish(TenantContext tenant, QuestionPackListing listing, PriceVersion price) {
    events.publish(
        new DomainEventEnvelope(
            UUID.randomUUID(),
            "question-pack.published",
            1,
            tenant.tenantId(),
            listing.packId(),
            listing.publishedAt(),
            listing.publishedAt(),
            tenant.correlationId(),
            null,
            "core-service",
            Map.of(
                "packId",
                listing.packId().toString(),
                "version",
                listing.packVersion(),
                "price",
                price.amount(),
                "currency",
                price.currency().name(),
                "licenseType",
                price.licenseType().name(),
                "priceVersion",
                price.version(),
                "publishedAt",
                listing.publishedAt().toString())));
  }
}
