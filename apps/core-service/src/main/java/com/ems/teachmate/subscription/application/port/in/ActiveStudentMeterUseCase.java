package com.ems.teachmate.subscription.application.port.in;

import com.ems.teachmate.subscription.application.command.ReviseActiveStudentSnapshotCommand;
import com.ems.teachmate.subscription.application.query.ActiveStudentMonthView;
import com.ems.teachmate.subscription.application.query.ActiveStudentPage;
import com.ems.teachmate.subscription.application.query.ActiveStudentReconciliationView;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

public interface ActiveStudentMeterUseCase {
  int DEFAULT_PAGE_SIZE = 50;

  boolean closeCycle(UUID workspaceId, YearMonth cycle);

  List<ActiveStudentMonthView> months(UUID workspaceId, YearMonth from, YearMonth to);

  ActiveStudentPage students(UUID workspaceId, YearMonth month, int page, int size);

  default ActiveStudentPage students(UUID workspaceId, YearMonth month, int page) {
    return students(workspaceId, month, page, DEFAULT_PAGE_SIZE);
  }

  ActiveStudentReconciliationView reconcile(UUID workspaceId, YearMonth month);

  ActiveStudentMonthView revise(ReviseActiveStudentSnapshotCommand command);

  int provisionalCount(UUID workspaceId);
}
