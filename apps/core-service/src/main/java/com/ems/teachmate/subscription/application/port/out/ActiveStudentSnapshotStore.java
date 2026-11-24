package com.ems.teachmate.subscription.application.port.out;

import com.ems.teachmate.subscription.application.query.ActiveStudentMonthSummary;
import com.ems.teachmate.subscription.domain.model.ActiveStudentSnapshot;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ActiveStudentSnapshotStore {
  boolean insertIfAbsent(ActiveStudentSnapshot snapshot);

  Optional<ActiveStudentSnapshot> findLatest(UUID workspaceId, YearMonth cycle);

  List<ActiveStudentMonthSummary> findLatestSummaries(
      UUID workspaceId, YearMonth from, YearMonth to);
}
