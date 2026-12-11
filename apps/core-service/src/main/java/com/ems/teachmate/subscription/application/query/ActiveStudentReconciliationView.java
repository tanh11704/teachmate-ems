package com.ems.teachmate.subscription.application.query;

import java.time.YearMonth;
import java.util.List;

public record ActiveStudentReconciliationView(
    YearMonth cycle,
    int latestRevision,
    Integer recordedCount,
    int recomputedCount,
    List<ActiveStudentPage.Item> added,
    List<ActiveStudentPage.Item> removed) {}
