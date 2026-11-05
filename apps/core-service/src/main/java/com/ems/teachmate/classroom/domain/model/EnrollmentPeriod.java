package com.ems.teachmate.classroom.domain.model;

import java.time.Instant;

public record EnrollmentPeriod(Instant startedAt, Instant endedAt, EnrollmentStatus endStatus) {}
