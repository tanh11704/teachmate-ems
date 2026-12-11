package com.ems.teachmate.subscription.presentation.mapper;

import com.ems.teachmate.subscription.application.query.ActiveStudentMeterStatus;
import com.ems.teachmate.subscription.application.query.ActiveStudentMonthView;
import com.ems.teachmate.subscription.application.query.ActiveStudentPage;
import com.ems.teachmate.subscription.application.query.ActiveStudentPage.Item;
import com.ems.teachmate.subscription.application.query.ActiveStudentReconciliationView;
import java.time.Instant;
import java.time.YearMonth;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ActiveStudentMeterMapper {
  Month month(ActiveStudentMonthView view);

  Page page(ActiveStudentPage view);

  Reconciliation reconciliation(ActiveStudentReconciliationView view);

  default String formatMonth(YearMonth month) {
    return month == null ? null : month.toString();
  }

  record Month(
      String cycle,
      ActiveStudentMeterStatus status,
      Integer revision,
      Integer ruleVersion,
      int studentCount,
      Instant computedAt) {}

  record MonthList(List<Month> items) {}

  record Page(
      String cycle,
      ActiveStudentMeterStatus status,
      List<Item> items,
      int page,
      int size,
      long total) {}

  record Reconciliation(
      String cycle,
      int latestRevision,
      Integer recordedCount,
      int recomputedCount,
      List<Item> added,
      List<Item> removed) {}
}
