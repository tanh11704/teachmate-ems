package com.ems.teachmate.subscription.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.ems.teachmate.audit.application.port.out.AuditEntryStore;
import com.ems.teachmate.audit.application.service.AuditTrailRecorderService;
import com.ems.teachmate.audit.domain.model.AuditAction;
import com.ems.teachmate.audit.domain.model.AuditEntry;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.audit.domain.model.AuditTarget;
import com.ems.teachmate.classroom.application.port.in.EnrollmentActivityQuery;
import com.ems.teachmate.classroom.application.query.EnrollmentStint;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase.AccountSummary;
import com.ems.teachmate.identity.domain.model.WorkspaceType;
import com.ems.teachmate.subscription.application.command.ReviseActiveStudentSnapshotCommand;
import com.ems.teachmate.subscription.application.port.out.ActiveStudentSnapshotStore;
import com.ems.teachmate.subscription.application.query.ActiveStudentMeterStatus;
import com.ems.teachmate.subscription.application.query.ActiveStudentMonthSummary;
import com.ems.teachmate.subscription.application.query.ActiveStudentMonthView;
import com.ems.teachmate.subscription.application.query.ActiveStudentPage;
import com.ems.teachmate.subscription.application.query.ActiveStudentPage.Item;
import com.ems.teachmate.subscription.application.query.ActiveStudentReconciliationView;
import com.ems.teachmate.subscription.application.service.ActiveStudentMeterService;
import com.ems.teachmate.subscription.domain.exception.ActiveStudentSnapshotConflictException;
import com.ems.teachmate.subscription.domain.exception.InvalidSubscriptionDataException;
import com.ems.teachmate.subscription.domain.exception.SubscriptionNotApplicableException;
import com.ems.teachmate.subscription.domain.model.ActiveStudentSnapshot;
import com.ems.teachmate.subscription.domain.model.BillingCycle;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class ActiveStudentMeterServiceTests {
  private static final Instant NOW = Instant.parse("2026-11-30T19:00:00Z");
  private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
  private static final YearMonth MONTH = YearMonth.of(2026, 11);
  private static final UUID A = new UUID(0, 1);
  private static final UUID B = new UUID(0, 2);
  private static final UUID C = new UUID(0, 3);
  private final AuditEntryStore audit = mock(AuditEntryStore.class);
  private final UUID workspace = UUID.randomUUID();
  private final UUID admin = UUID.randomUUID();
  private final EnrollmentActivityQuery enrollment = mock(EnrollmentActivityQuery.class);
  private final ActiveStudentSnapshotStore store = mock(ActiveStudentSnapshotStore.class);
  private final AccountLookupUseCase accounts = mock(AccountLookupUseCase.class);
  private final ActiveStudentMeterService meter =
      new ActiveStudentMeterService(
          enrollment,
          store,
          accounts,
          Clock.fixed(NOW, ZONE),
          ZONE,
          new AuditTrailRecorderService(audit, () -> "test-correlation"));

  @BeforeEach
  void workspaceExists() {
    when(accounts.workspaceType(workspace)).thenReturn(Optional.of(WorkspaceType.PERSONAL));
  }

  @Test
  void closesOnceAndRejectsOpenMonth() {
    live(MONTH, A, A);
    when(store.insertIfAbsent(any())).thenReturn(true, false);
    assertThat(meter.closeCycle(workspace, MONTH)).isTrue();
    assertThat(meter.closeCycle(workspace, MONTH)).isFalse();
    assertThatThrownBy(() -> meter.closeCycle(workspace, MONTH.plusMonths(1)))
        .isInstanceOf(InvalidSubscriptionDataException.class)
        .hasFieldOrPropertyWithValue("field", "month");
    verifyNoInteractions(audit);
  }

  @Test
  void listsClosedMissingAndProvisionalInOrder() {
    YearMonth missing = MONTH.minusMonths(1);
    YearMonth current = MONTH.plusMonths(1);
    when(store.findLatestSummaries(workspace, missing, MONTH))
        .thenReturn(List.of(new ActiveStudentMonthSummary(MONTH, 2, 1, 9, NOW)));
    Instant from = new BillingCycle(missing).startsAt(ZONE);
    BillingCycle currentCycle = new BillingCycle(current);
    when(enrollment.stintsBetween(workspace, from, currentCycle.endsAt(ZONE)))
        .thenReturn(
            List.of(
                new EnrollmentStint(A, from, null, null),
                new EnrollmentStint(B, currentCycle.startsAt(ZONE), null, null)));
    live(current, A, B);
    assertThat(meter.months(workspace, missing, current))
        .satisfiesExactly(
            view -> {
              assertThat(view.status()).isEqualTo(ActiveStudentMeterStatus.MISSING);
              assertThat(view.studentCount()).isEqualTo(1);
            },
            view -> {
              assertThat(view.status()).isEqualTo(ActiveStudentMeterStatus.CLOSED);
              assertThat(view.studentCount()).isEqualTo(9);
            },
            view -> {
              assertThat(view.status()).isEqualTo(ActiveStudentMeterStatus.PROVISIONAL);
              assertThat(view.studentCount()).isEqualTo(2);
            });
    assertThat(meter.provisionalCount(workspace)).isEqualTo(2);
  }

  @Test
  void loadsThreeMissingMonthsInOneQueryAndCountsOnlyTheOverlappingMonth() {
    YearMonth fromMonth = MONTH.minusMonths(2);
    BillingCycle middle = new BillingCycle(MONTH.minusMonths(1));
    Instant from = new BillingCycle(fromMonth).startsAt(ZONE);
    Instant to = new BillingCycle(MONTH).endsAt(ZONE);
    when(enrollment.stintsBetween(workspace, from, to))
        .thenReturn(
            List.of(new EnrollmentStint(A, middle.startsAt(ZONE), middle.endsAt(ZONE), null)));

    List<ActiveStudentMonthView> views = meter.months(workspace, fromMonth, MONTH);
    assertThat(views).extracting(ActiveStudentMonthView::studentCount).containsExactly(0, 1, 0);
    assertThat(views).allMatch(view -> view.status() == ActiveStudentMeterStatus.MISSING);
    verify(enrollment, times(1)).stintsBetween(workspace, from, to);
    verifyNoMoreInteractions(enrollment);
  }

  @Test
  void skipsEnrollmentQueryWhenEveryMonthIsClosed() {
    when(store.findLatestSummaries(workspace, MONTH, MONTH))
        .thenReturn(List.of(new ActiveStudentMonthSummary(MONTH, 1, 1, 3, NOW)));
    assertThat(meter.months(workspace, MONTH, MONTH))
        .extracting(ActiveStudentMonthView::studentCount)
        .containsExactly(3);
    verifyNoMoreInteractions(enrollment);
  }

  @Test
  void rejectsInvalidRangesAndIneligibleWorkspaces() {
    assertThatThrownBy(() -> meter.months(workspace, null, MONTH))
        .isInstanceOf(InvalidSubscriptionDataException.class)
        .hasFieldOrPropertyWithValue("field", "from");
    for (YearMonth to : List.of(MONTH.minusMonths(25), MONTH.minusMonths(1), MONTH.plusMonths(2))) {
      YearMonth from = to.equals(MONTH.minusMonths(25)) ? to.minusMonths(24) : MONTH;
      assertThatThrownBy(() -> meter.months(workspace, from, to))
          .isInstanceOf(InvalidSubscriptionDataException.class)
          .hasFieldOrPropertyWithValue("field", "to");
    }
    when(accounts.workspaceType(workspace))
        .thenReturn(Optional.of(WorkspaceType.ACCOUNT), Optional.empty());
    for (int attempt = 0; attempt < 2; attempt++) {
      assertThatThrownBy(() -> meter.months(workspace, MONTH, MONTH))
          .isInstanceOf(SubscriptionNotApplicableException.class);
    }
  }

  @Test
  void pagesBeforeLookingUpNamesOnceAndKeepsInactiveStudents() {
    recorded(A, B, C);
    ActiveStudentPage page = meter.students(workspace, MONTH, 0, 1);
    assertThat(page.items()).containsExactly(new Item(A, null));
    assertThat(meter.students(workspace, MONTH, 1, 1).items()).containsExactly(new Item(B, null));
    assertThat(page.total()).isEqualTo(3);
    when(accounts.activeAccounts(List.of(A, B)))
        .thenReturn(Map.of(A, new AccountSummary(A, null, "A")));
    assertThat(meter.students(workspace, MONTH, 0, 2).items())
        .containsExactly(new Item(A, "A"), new Item(B, null));
    verify(accounts).activeAccounts(List.of(A, B));
    assertThat(meter.students(workspace, MONTH, 1).size()).isEqualTo(50);
    assertThatThrownBy(() -> meter.students(workspace, MONTH, -1, 1))
        .isInstanceOf(InvalidSubscriptionDataException.class)
        .hasFieldOrPropertyWithValue("field", "page");
    assertThatThrownBy(() -> meter.students(workspace, MONTH, 0, 101))
        .isInstanceOf(InvalidSubscriptionDataException.class)
        .hasFieldOrPropertyWithValue("field", "size");
  }

  @Test
  void reconcilesAddedAndRemoved() {
    recorded(A, B);
    live(MONTH, B, C);
    ActiveStudentReconciliationView view = meter.reconcile(workspace, MONTH);
    assertThat(view.added()).containsExactly(new Item(C, null));
    assertThat(view.removed()).containsExactly(new Item(A, null));
    assertThat(view.recordedCount()).isEqualTo(2);
    assertThat(view.recomputedCount()).isEqualTo(2);
  }

  @Test
  void revisesMissingMonthAndRejectsLostInsertRace() {
    live(MONTH, A);
    when(store.insertIfAbsent(any())).thenReturn(true, false);
    assertThat(meter.revise(command(0)).revision()).isEqualTo(1);
    ArgumentCaptor<ActiveStudentSnapshot> captured =
        ArgumentCaptor.forClass(ActiveStudentSnapshot.class);
    verify(store).insertIfAbsent(captured.capture());
    assertThat(captured.getValue().createdBy()).isEqualTo(admin);
    assertTrail(null, 1, 1);
    assertThatThrownBy(() -> meter.revise(command(0)))
        .isInstanceOf(ActiveStudentSnapshotConflictException.class);
  }

  @Test
  void revisesExistingSnapshot() {
    recorded(A);
    live(MONTH, A, B);
    when(store.insertIfAbsent(any())).thenReturn(true);
    meter.revise(command(1));
    assertTrail(Map.of("studentCount", 1, "revision", 1), 2, 2);
  }

  @Test
  void propagatesTrailFailure() {
    live(MONTH, A);
    when(store.insertIfAbsent(any())).thenReturn(true);
    RuntimeException failure = new RuntimeException("audit write failed");
    doThrow(failure).when(audit).append(any());
    assertThatThrownBy(() -> meter.revise(command(0))).isSameAs(failure);
  }

  private void assertTrail(Map<String, Object> before, int count, int revision) {
    ArgumentCaptor<AuditEntry> captured = ArgumentCaptor.forClass(AuditEntry.class);
    InOrder order = inOrder(store, audit);
    order.verify(store).insertIfAbsent(any());
    order.verify(audit).append(captured.capture());
    AuditEntry entry = captured.getValue();
    assertThat(entry)
        .isEqualTo(
            new AuditEntry(
                entry.id(),
                NOW,
                AuditSource.ACTIVE_STUDENT,
                new AuditAction("ACTIVE_STUDENT_SNAPSHOT_REVISED"),
                admin,
                workspace,
                new AuditTarget("ACTIVE_STUDENT_SNAPSHOT", workspace + ":" + MONTH),
                "test-correlation",
                command(0).reason(),
                before,
                Map.of("studentCount", count, "revision", revision)));
  }

  @Test
  void rejectsStaleAndNoOpRevisions() {
    recorded(A);
    live(MONTH, A);
    assertThatThrownBy(() -> meter.revise(command(0)))
        .isInstanceOf(ActiveStudentSnapshotConflictException.class);
    assertThatThrownBy(() -> meter.revise(command(1)))
        .isInstanceOf(InvalidSubscriptionDataException.class)
        .hasFieldOrPropertyWithValue("field", "month");
    verifyNoInteractions(audit);
  }

  private void live(YearMonth month, UUID... ids) {
    BillingCycle cycle = new BillingCycle(month);
    Instant from = cycle.startsAt(ZONE);
    when(enrollment.stintsBetween(workspace, from, cycle.endsAt(ZONE)))
        .thenReturn(
            List.of(ids).stream().map(id -> new EnrollmentStint(id, from, null, null)).toList());
  }

  private void recorded(UUID... ids) {
    when(store.findLatest(workspace, MONTH))
        .thenReturn(
            Optional.of(ActiveStudentSnapshot.closedByJob(workspace, MONTH, Set.of(ids), NOW)));
  }

  private ReviseActiveStudentSnapshotCommand command(int revision) {
    return new ReviseActiveStudentSnapshotCommand(workspace, MONTH, revision, "Đối soát", admin);
  }
}
