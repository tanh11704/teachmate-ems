package com.ems.teachmate.classroom.application.query;

import java.time.Instant;

public record EnrollmentPeriodView(Instant startedAt, Instant endedAt, String endStatus) {}
