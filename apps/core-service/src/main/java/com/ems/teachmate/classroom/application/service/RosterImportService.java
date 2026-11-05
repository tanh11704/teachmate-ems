package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.application.command.RosterImportRowInput;
import com.ems.teachmate.classroom.application.port.in.ClassroomAccess;
import com.ems.teachmate.classroom.application.port.in.RosterImportUseCase;
import com.ems.teachmate.classroom.application.port.out.ClassroomInvitationStore;
import com.ems.teachmate.classroom.application.port.out.EnrollmentLifecycleStore;
import com.ems.teachmate.classroom.application.port.out.EnrollmentStore;
import com.ems.teachmate.classroom.application.query.RosterImportPreview;
import com.ems.teachmate.classroom.application.query.RosterImportReport;
import com.ems.teachmate.classroom.domain.exception.ArchivedClassroomModificationException;
import com.ems.teachmate.classroom.domain.exception.RosterImportRejectedException;
import com.ems.teachmate.classroom.domain.model.ClassroomInvitation;
import com.ems.teachmate.classroom.domain.model.ClassroomStatus;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.RosterImportRowReason;
import com.ems.teachmate.identity.application.port.in.AccountDirectoryUseCase;
import com.ems.teachmate.identity.application.port.in.AccountDirectoryUseCase.StudentCandidate;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RosterImportService implements RosterImportUseCase {
  private final ClassroomAccess access;
  private final EnrollmentLifecycleStore lifecycle;
  private final EnrollmentStore enrollments;
  private final ClassroomInvitationStore invitations;
  private final AccountDirectoryUseCase accounts;
  private final Clock clock;

  private final int maxRows;

  public RosterImportService(
      ClassroomAccess access,
      EnrollmentLifecycleStore lifecycle,
      EnrollmentStore enrollments,
      ClassroomInvitationStore invitations,
      AccountDirectoryUseCase accounts,
      Clock clock,
      @Value("${teachmate.classroom.roster-import.max-rows:500}") int maxRows) {
    this.access = access;
    this.lifecycle = lifecycle;
    this.enrollments = enrollments;
    this.invitations = invitations;
    this.accounts = accounts;
    this.clock = clock;
    this.maxRows = maxRows;
  }

  @Transactional(readOnly = true)
  public RosterImportPreview preview(
      TenantContext tenant, UUID classroomId, String fileName, String csv, String emailColumn) {
    access.requireManageable(tenant, classroomId);
    if (lifecycle.findClass(tenant, classroomId).status() == ClassroomStatus.ARCHIVED)
      throw new ArchivedClassroomModificationException();
    RosterCsvParser.Parsed parsed = RosterCsvParser.parse(csv, emailColumn, maxRows);
    List<Input> inputs =
        parsed.rows().stream()
            .map(
                row ->
                    new Input(row.rowNumber(), row.cells().get(parsed.emailIndex()), row.cells()))
            .toList();
    List<Verdict> verdicts = evaluate(tenant, classroomId, inputs, clock.instant());
    List<RosterImportPreview.Row> rows =
        verdicts.stream()
            .map(
                v ->
                    new RosterImportPreview.Row(
                        v.rowNumber(),
                        v.email(),
                        v.candidate() == null ? null : v.candidate().maskedEmail(),
                        v.candidate() == null ? null : v.candidate().displayName(),
                        outcome(v.reason()),
                        v.reason().name(),
                        v.reason().message()))
            .toList();
    return new RosterImportPreview(
        fileName,
        parsed.headers(),
        parsed.headers().get(parsed.emailIndex()),
        rows.size(),
        rows,
        new RosterImportPreview.Summary(
            count(verdicts, "INVITE"), count(verdicts, "SKIP"), count(verdicts, "FAIL")));
  }

  @Transactional(timeout = 5)
  public RosterImportReport commit(
      TenantContext tenant, UUID classroomId, List<RosterImportRowInput> rows) {
    access.requireManageable(tenant, classroomId);
    if (lifecycle.lockClass(tenant, classroomId).status() == ClassroomStatus.ARCHIVED)
      throw new ArchivedClassroomModificationException();
    if (rows == null || rows.isEmpty() || rows.size() > maxRows)
      throw new RosterImportRejectedException(
          "VALIDATION_ERROR", "/rows", "Số dòng nhập không hợp lệ.");
    Set<Integer> numbers = new HashSet<>();
    for (RosterImportRowInput row : rows)
      if (row == null
          || row.rowNumber() < 1
          || !numbers.add(row.rowNumber())
          || row.email() == null
          || row.email().length() > 254)
        throw new RosterImportRejectedException(
            "VALIDATION_ERROR", "/rows", "Dòng nhập không hợp lệ.");
    Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    List<Verdict> verdicts =
        evaluate(
            tenant,
            classroomId,
            rows.stream()
                .map(row -> new Input(row.rowNumber(), row.email(), List.of(row.email())))
                .toList(),
            now);
    List<RosterImportReport.Row> result = new ArrayList<>();
    for (Verdict verdict : verdicts) {
      ClassroomInvitation created = null;
      RosterImportRowReason reason = verdict.reason();
      if (reason == RosterImportRowReason.INVITATION_READY) {
        ClassroomInvitation previous = verdict.previous();
        if (previous != null)
          invitations.save(
              new ClassroomInvitation(
                  previous.id(),
                  previous.workspaceId(),
                  previous.classroomId(),
                  previous.studentId(),
                  previous.createdBy(),
                  previous.createdAt(),
                  previous.expiresAt(),
                  null,
                  true));
        created =
            invitations.save(
                new ClassroomInvitation(
                    UUID.randomUUID(),
                    tenant.tenantId(),
                    classroomId,
                    verdict.candidate().accountId(),
                    tenant.accountId(),
                    now,
                    now.plus(ClassroomInvitation.VALIDITY),
                    null,
                    false));
        reason = RosterImportRowReason.INVITATION_CREATED;
      }
      result.add(
          new RosterImportReport.Row(
              verdict.rowNumber(),
              verdict.candidate() == null ? null : verdict.candidate().maskedEmail(),
              created != null ? "INVITED" : outcome(reason).equals("SKIP") ? "SKIPPED" : "FAILED",
              reason.name(),
              reason.message(),
              created == null ? null : created.id(),
              created == null ? null : created.expiresAt()));
    }
    int created = (int) result.stream().filter(r -> r.outcome().equals("INVITED")).count();
    int skipped = (int) result.stream().filter(r -> r.outcome().equals("SKIPPED")).count();
    return new RosterImportReport(
        created, skipped, result.size() - created - skipped, List.copyOf(result));
  }

  private record Input(int rowNumber, String email, List<String> cells) {}

  private record Verdict(
      int rowNumber,
      String email,
      StudentCandidate candidate,
      ClassroomInvitation previous,
      RosterImportRowReason reason) {}

  private List<Verdict> evaluate(
      TenantContext tenant, UUID classroomId, List<Input> inputs, Instant now) {
    Set<String> normalized = new HashSet<>();
    for (Input input : inputs)
      if (basicReason(input.email(), input.cells()) == null)
        normalized.add(normalize(input.email()));
    Map<String, StudentCandidate> candidates = accounts.studentsByEmails(tenant, normalized);
    List<UUID> ids = candidates.values().stream().map(StudentCandidate::accountId).toList();
    Map<UUID, Enrollment> existing =
        enrollments.findByStudents(tenant.tenantId(), classroomId, ids);
    Map<UUID, ClassroomInvitation> pending =
        invitations.pending(tenant.tenantId(), classroomId, ids);
    Set<String> seen = new HashSet<>();
    List<Verdict> result = new ArrayList<>();
    for (Input input : inputs) {
      String email = normalize(input.email());
      RosterImportRowReason reason = basicReason(input.email(), input.cells());
      // First occurrence wins even if another cell made that occurrence unsafe.
      boolean duplicate = !email.isEmpty() && !seen.add(email);
      StudentCandidate candidate = reason == null ? candidates.get(email) : null;
      ClassroomInvitation previous = candidate == null ? null : pending.get(candidate.accountId());
      if (reason == null && duplicate) reason = RosterImportRowReason.DUPLICATE_IN_FILE;
      if (reason == null && (candidate == null || !candidate.eligible()))
        reason = RosterImportRowReason.STUDENT_NOT_FOUND;
      if (reason == null && candidate.suspended()) reason = RosterImportRowReason.STUDENT_SUSPENDED;
      Enrollment enrolled = candidate == null ? null : existing.get(candidate.accountId());
      if (reason == null && enrolled != null)
        reason =
            switch (enrolled.status()) {
              case ACTIVE -> RosterImportRowReason.ALREADY_ACTIVE;
              case WITHDRAWN -> RosterImportRowReason.ALREADY_WITHDRAWN;
              case REMOVED -> RosterImportRowReason.ENROLLMENT_REMOVED;
            };
      if (reason == null && previous != null && previous.pendingAt(now))
        reason = RosterImportRowReason.ALREADY_INVITED;
      if (reason == null) reason = RosterImportRowReason.INVITATION_READY;
      result.add(
          new Verdict(
              input.rowNumber(),
              email,
              candidate != null && candidate.eligible() ? candidate : null,
              previous,
              reason));
    }
    return result;
  }

  public static String normalize(String email) {
    return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
  }

  public static RosterImportRowReason basicReason(String email, List<String> cells) {
    for (String cell : cells)
      if (!cell.isEmpty() && "=+-@\t\r".indexOf(cell.charAt(0)) >= 0)
        return RosterImportRowReason.CSV_UNSAFE_VALUE;
    String normalized = normalize(email);
    if (normalized.isEmpty()
        || normalized.length() > 254
        || !normalized.matches("[^\\s@]+@[^\\s@.]+(?:\\.[^\\s@.]+)+"))
      return RosterImportRowReason.EMAIL_INVALID;
    return null;
  }

  private static String outcome(RosterImportRowReason reason) {
    return switch (reason) {
      case INVITATION_READY -> "INVITE";
      case ALREADY_ACTIVE, ALREADY_WITHDRAWN, ALREADY_INVITED -> "SKIP";
      default -> "FAIL";
    };
  }

  private static int count(List<Verdict> verdicts, String outcome) {
    return (int) verdicts.stream().filter(v -> outcome(v.reason()).equals(outcome)).count();
  }
}
