package com.ems.teachmate.subscription.application.query;

import java.time.Instant;
import java.time.YearMonth;

public record ActiveStudentMonthView(
    YearMonth cycle,
    ActiveStudentMeterStatus status,
    Integer revision,
    Integer ruleVersion,
    int studentCount,
    Instant computedAt) {}
