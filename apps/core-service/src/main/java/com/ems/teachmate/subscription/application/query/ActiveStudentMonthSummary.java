package com.ems.teachmate.subscription.application.query;

import java.time.Instant;
import java.time.YearMonth;

public record ActiveStudentMonthSummary(
    YearMonth cycle, int revision, int ruleVersion, int studentCount, Instant computedAt) {}
