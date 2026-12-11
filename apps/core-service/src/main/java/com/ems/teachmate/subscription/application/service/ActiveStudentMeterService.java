package com.ems.teachmate.subscription.application.service;

import com.ems.teachmate.audit.application.command.RecordAuditCommand;
import com.ems.teachmate.audit.application.port.in.AuditTrailRecorder;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.classroom.application.port.in.EnrollmentActivityQuery;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase.AccountSummary;
import com.ems.teachmate.identity.domain.model.WorkspaceType;
import com.ems.teachmate.subscription.application.command.ReviseActiveStudentSnapshotCommand;
import com.ems.teachmate.subscription.application.port.in.ActiveStudentMeterUseCase;
import com.ems.teachmate.subscription.application.port.out.ActiveStudentSnapshotStore;
import com.ems.teachmate.subscription.application.query.ActiveStudentMeterStatus;
import com.ems.teachmate.subscription.application.query.ActiveStudentMonthSummary;
import com.ems.teachmate.subscription.application.query.ActiveStudentMonthView;
import com.ems.teachmate.subscription.application.query.ActiveStudentPage;
import com.ems.teachmate.subscription.application.query.ActiveStudentPage.Item;
import com.ems.teachmate.subscription.application.query.ActiveStudentReconciliationView;
import com.ems.teachmate.subscription.domain.exception.ActiveStudentSnapshotConflictException;
import com.ems.teachmate.subscription.domain.exception.InvalidSubscriptionDataException;
import com.ems.teachmate.subscription.domain.exception.SubscriptionNotApplicableException;
import com.ems.teachmate.subscription.domain.model.ActiveStudentSnapshot;
import com.ems.teachmate.subscription.domain.model.BillingCycle;
import com.ems.teachmate.subscription.domain.model.StudentEnrollmentSpan;
import com.ems.teachmate.subscription.domain.service.ActiveStudentRule;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ActiveStudentMeterService implements ActiveStudentMeterUseCase {
  private final EnrollmentActivityQuery enrollment;
  private final ActiveStudentSnapshotStore snapshots;
  private final AccountLookupUseCase accounts;
  private final Clock clock;
  private final AuditTrailRecorder recorder;
  private final ZoneId zone;

  public ActiveStudentMeterService(
      EnrollmentActivityQuery enrollment,
      ActiveStudentSnapshotStore snapshots,
      AccountLookupUseCase accounts,
      Clock clock,
      @Value("${teachmate.time-zone:Asia/Ho_Chi_Minh}") ZoneId zone,
      AuditTrailRecorder recorder) {
    this.enrollment = enrollment;
    this.snapshots = snapshots;
    this.accounts = accounts;
    this.clock = clock;
    this.recorder = recorder;
    this.zone = zone;
  }

  @Override
  @Transactional
  public boolean closeCycle(UUID workspaceId, YearMonth month) {
    Instant now = now();
    BillingCycle cycle = closedCycle(month, now);
    requireWorkspace(workspaceId);
    return snapshots.insertIfAbsent(
        ActiveStudentSnapshot.closedByJob(workspaceId, month, counted(workspaceId, cycle), now));
  }

  @Override
  public List<ActiveStudentMonthView> months(UUID workspaceId, YearMonth from, YearMonth to) {
    Instant now = now();
    YearMonth current = BillingCycle.of(now, zone).month();
    if (from == null) throw new InvalidSubscriptionDataException("from", "Thiếu tháng bắt đầu.");
    if (to == null
        || to.isBefore(from)
        || to.isAfter(current)
        || ChronoUnit.MONTHS.between(from, to) >= 24) {
      throw new InvalidSubscriptionDataException(
          "to", "Khoảng tháng không hợp lệ hoặc vượt 24 tháng.");
    }
    requireWorkspace(workspaceId);
    YearMonth lastClosed = to.equals(current) ? to.minusMonths(1) : to;
    Map<YearMonth, ActiveStudentMonthSummary> summaries =
        from.isAfter(lastClosed)
            ? Map.of()
            : snapshots.findLatestSummaries(workspaceId, from, lastClosed).stream()
                .collect(Collectors.toMap(ActiveStudentMonthSummary::cycle, Function.identity()));
    long monthCount = ChronoUnit.MONTHS.between(from, to) + 1;
    List<StudentEnrollmentSpan> spans =
        summaries.size() == monthCount
            ? List.of()
            : spans(
                workspaceId,
                new BillingCycle(from).startsAt(zone),
                new BillingCycle(to).endsAt(zone));
    List<ActiveStudentMonthView> views = new ArrayList<>();
    for (YearMonth month = from; !month.isAfter(to); month = month.plusMonths(1)) {
      ActiveStudentMonthSummary summary = summaries.get(month);
      views.add(
          summary == null
              ? new ActiveStudentMonthView(
                  month,
                  liveStatus(month, current),
                  null,
                  null,
                  counted(new BillingCycle(month), spans).size(),
                  now)
              : new ActiveStudentMonthView(
                  month,
                  ActiveStudentMeterStatus.CLOSED,
                  summary.revision(),
                  summary.ruleVersion(),
                  summary.studentCount(),
                  summary.computedAt()));
    }
    return List.copyOf(views);
  }

  @Override
  public ActiveStudentPage students(UUID workspaceId, YearMonth month, int page, int size) {
    BillingCycle cycle = new BillingCycle(month);
    YearMonth current = BillingCycle.of(now(), zone).month();
    if (month.isAfter(current))
      throw new InvalidSubscriptionDataException("month", "Tháng chưa bắt đầu.");
    if (page < 0) throw new InvalidSubscriptionDataException("page", "Trang không được âm.");
    if (size < 1 || size > 100)
      throw new InvalidSubscriptionDataException("size", "Cỡ trang phải từ 1 đến 100.");
    requireWorkspace(workspaceId);
    Optional<ActiveStudentSnapshot> snapshot =
        month.equals(current) ? Optional.empty() : snapshots.findLatest(workspaceId, month);
    Set<UUID> students =
        snapshot.map(ActiveStudentSnapshot::students).orElseGet(() -> counted(workspaceId, cycle));
    List<UUID> ids = students.stream().sorted().skip((long) page * size).limit(size).toList();
    return new ActiveStudentPage(
        month,
        snapshot.isPresent() ? ActiveStudentMeterStatus.CLOSED : liveStatus(month, current),
        items(ids, names(ids)),
        page,
        size,
        students.size());
  }

  @Override
  public ActiveStudentReconciliationView reconcile(UUID workspaceId, YearMonth month) {
    BillingCycle cycle = closedCycle(month, now());
    requireWorkspace(workspaceId);
    Optional<ActiveStudentSnapshot> snapshot = snapshots.findLatest(workspaceId, month);
    Set<UUID> recorded = snapshot.map(ActiveStudentSnapshot::students).orElse(Set.of());
    Set<UUID> recomputed = counted(workspaceId, cycle);
    List<UUID> added = difference(recomputed, recorded);
    List<UUID> removed = difference(recorded, recomputed);
    List<UUID> changed = new ArrayList<>(added);
    changed.addAll(removed);
    Map<UUID, AccountSummary> names = names(changed);
    return new ActiveStudentReconciliationView(
        month,
        snapshot.map(ActiveStudentSnapshot::revision).orElse(0),
        snapshot.map(ActiveStudentSnapshot::studentCount).orElse(null),
        recomputed.size(),
        items(added, names),
        items(removed, names));
  }

  @Override
  @Transactional
  public ActiveStudentMonthView revise(ReviseActiveStudentSnapshotCommand command) {
    Instant now = now();
    BillingCycle cycle = closedCycle(command.month(), now);
    UUID workspaceId = command.workspaceId();
    requireWorkspace(workspaceId);
    Optional<ActiveStudentSnapshot> previous = snapshots.findLatest(workspaceId, command.month());
    int revision = previous.map(ActiveStudentSnapshot::revision).orElse(0);
    if (command.expectedRevision() != revision) throw new ActiveStudentSnapshotConflictException();
    Set<UUID> students = counted(workspaceId, cycle);
    ActiveStudentSnapshot next =
        previous.isPresent()
            ? previous.get().revise(revision, students, command.reason(), command.actorId(), now)
            : ActiveStudentSnapshot.firstByAdmin(
                workspaceId,
                command.month(),
                revision,
                students,
                command.reason(),
                command.actorId(),
                now);
    if (!snapshots.insertIfAbsent(next)) throw new ActiveStudentSnapshotConflictException();
    recorder.record(
        new RecordAuditCommand(
            AuditSource.ACTIVE_STUDENT,
            "ACTIVE_STUDENT_SNAPSHOT_REVISED",
            command.actorId(),
            workspaceId,
            "ACTIVE_STUDENT_SNAPSHOT",
            workspaceId + ":" + command.month(),
            command.reason(),
            previous.map(this::auditSnapshot).orElse(null),
            auditSnapshot(next),
            now));
    return new ActiveStudentMonthView(
        next.cycle(),
        ActiveStudentMeterStatus.CLOSED,
        next.revision(),
        next.ruleVersion(),
        next.studentCount(),
        next.computedAt());
  }

  @Override
  public int provisionalCount(UUID workspaceId) {
    requireWorkspace(workspaceId);
    return counted(workspaceId, BillingCycle.of(now(), zone)).size();
  }

  private Map<String, Object> auditSnapshot(ActiveStudentSnapshot snapshot) {
    return Map.of("studentCount", snapshot.studentCount(), "revision", snapshot.revision());
  }

  private void requireWorkspace(UUID workspaceId) {
    WorkspaceType type =
        accounts.workspaceType(workspaceId).orElseThrow(SubscriptionNotApplicableException::new);
    if (type != WorkspaceType.PERSONAL && type != WorkspaceType.ORGANIZATION) {
      throw new SubscriptionNotApplicableException();
    }
  }

  private BillingCycle closedCycle(YearMonth month, Instant now) {
    BillingCycle cycle = new BillingCycle(month);
    if (!cycle.isClosedAt(now, zone))
      throw new InvalidSubscriptionDataException("month", "Tháng chưa kết thúc.");
    return cycle;
  }

  private Set<UUID> counted(UUID workspaceId, BillingCycle cycle) {
    return counted(cycle, spans(workspaceId, cycle.startsAt(zone), cycle.endsAt(zone)));
  }

  private Set<UUID> counted(BillingCycle cycle, List<StudentEnrollmentSpan> spans) {
    return ActiveStudentRule.countedStudents(cycle.startsAt(zone), cycle.endsAt(zone), spans);
  }

  private List<StudentEnrollmentSpan> spans(UUID workspaceId, Instant from, Instant to) {
    return enrollment.stintsBetween(workspaceId, from, to).stream()
        .map(
            row ->
                new StudentEnrollmentSpan(
                    row.studentId(), row.startedAt(), row.endedAt(), row.classroomArchivedAt()))
        .toList();
  }

  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MICROS);
  }

  private static ActiveStudentMeterStatus liveStatus(YearMonth month, YearMonth current) {
    return month.equals(current)
        ? ActiveStudentMeterStatus.PROVISIONAL
        : ActiveStudentMeterStatus.MISSING;
  }

  private Map<UUID, AccountSummary> names(List<UUID> ids) {
    return ids.isEmpty() ? Map.of() : accounts.activeAccounts(ids);
  }

  private static List<Item> items(List<UUID> ids, Map<UUID, AccountSummary> names) {
    return ids.stream()
        .map(
            id ->
                new Item(
                    id,
                    Optional.ofNullable(names.get(id))
                        .map(AccountSummary::displayName)
                        .orElse(null)))
        .toList();
  }

  private static List<UUID> difference(Set<UUID> left, Set<UUID> right) {
    return left.stream().filter(id -> !right.contains(id)).sorted().toList();
  }
}
