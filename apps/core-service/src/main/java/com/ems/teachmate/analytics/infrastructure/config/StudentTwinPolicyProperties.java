package com.ems.teachmate.analytics.infrastructure.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("teachmate.student-twin.policy")
public record StudentTwinPolicyProperties(
    @DefaultValue("d13-unconfigured") String version,
    Integer emergingMinAttempts,
    Integer emergingMinValidItems,
    Integer establishedMinAttempts,
    Integer establishedMinValidItems,
    Duration maxEvidenceAge) {}
