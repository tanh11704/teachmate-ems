package com.ems.teachmate.attempt.application.service;

import com.ems.teachmate.assessment.application.port.in.AssignmentResultsAccess;
import com.ems.teachmate.attempt.application.port.in.AssignmentResults.Student;
import com.ems.teachmate.attempt.application.port.in.QuestionFeedbacks;
import com.ems.teachmate.attempt.application.port.out.AttemptStore;
import com.ems.teachmate.attempt.application.port.out.ProcessingConsent;
import com.ems.teachmate.attempt.application.port.out.QuestionFeedbackStore;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptItem;
import com.ems.teachmate.attempt.domain.model.AttemptStatus;
import com.ems.teachmate.attempt.domain.model.QuestionFeedback;
import com.ems.teachmate.attempt.domain.model.QuestionFeedback.Category;
import com.ems.teachmate.attempt.domain.model.QuestionFeedback.Status;
import com.ems.teachmate.audit.application.command.RecordAuditCommand;
import com.ems.teachmate.audit.application.port.in.AuditTrailRecorder;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class QuestionFeedbackService implements QuestionFeedbacks {
  private final OwnedAttemptLoader owned;
  private final AttemptStore attempts;
  private final QuestionFeedbackStore feedback;
  private final ProcessingConsent consent;
  private final AssignmentResultsAccess access;
  private final AccountLookupUseCase accounts;
  private final AuditTrailRecorder audit;
  private final Clock clock;

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public Submission submit(
      TenantContext tenant, UUID attemptId, UUID questionId, String category, String comment) {
    Attempt attempt = owned.load(tenant, attemptId);
    if (attempts
            .lockStatus(attempt)
            .orElseThrow(() -> new AttemptException(AttemptError.ATTEMPT_NOT_FOUND))
        != AttemptStatus.SUBMITTED) throw new AttemptException(AttemptError.ATTEMPT_NOT_SUBMITTED);
    AttemptItem item =
        attempts.items(attempt).stream()
            .filter(row -> row.questionId().equals(questionId))
            .findFirst()
            .orElseThrow(() -> new AttemptException(AttemptError.ATTEMPT_ITEM_NOT_FOUND));
    consent.requireAllowed(attempt.studentId());
    Category kind = category(category);
    String text = comment == null ? "" : comment.strip();
    if (text.isEmpty() || !validText(text, 1000))
      throw new AttemptException(AttemptError.QUESTION_FEEDBACK_INVALID, "/comment");
    QuestionFeedback report =
        new QuestionFeedback(
            UUID.randomUUID(),
            attempt.id(),
            questionId,
            attempt.studentId(),
            item.position(),
            kind,
            text,
            Status.OPEN,
            clock.instant().truncatedTo(ChronoUnit.MICROS),
            null,
            null,
            null,
            null);
    if (feedback.insert(attempt.workspaceId(), report))
      return new Submission(view(report, null), true);
    QuestionFeedback previous =
        feedback
            .find(attempt, questionId)
            .orElseThrow(() -> new AttemptException(AttemptError.QUESTION_FEEDBACK_NOT_FOUND));
    if (previous.category() != kind || !previous.comment().equals(text))
      throw new AttemptException(AttemptError.QUESTION_FEEDBACK_ALREADY_SUBMITTED);
    return new Submission(view(previous, null), false);
  }

  @Override
  @Transactional(readOnly = true)
  public Listing listOwn(TenantContext tenant, UUID attemptId) {
    Attempt attempt = owned.load(tenant, attemptId);
    return new Listing(
        feedback.forAttempt(attempt).stream().map(report -> view(report, null)).toList());
  }

  @Override
  @Transactional(readOnly = true)
  public Listing listForAssignment(TenantContext tenant, UUID assessmentId, UUID assignmentId) {
    UUID workspaceId = access.requireRead(tenant, assessmentId, assignmentId).workspaceId();
    List<QuestionFeedback> reports = feedback.forAssignment(workspaceId, assignmentId);
    Map<UUID, String> names =
        accounts.accountDisplayNames(
            reports.stream().map(QuestionFeedback::studentId).distinct().toList());
    return new Listing(
        reports.stream()
            .map(
                report ->
                    view(report, new Student(report.studentId(), names.get(report.studentId()))))
            .toList());
  }

  @Override
  @Transactional
  public Feedback dismiss(
      TenantContext tenant, UUID assessmentId, UUID assignmentId, UUID feedbackId, String note) {
    UUID workspaceId = access.requireRelease(tenant, assessmentId, assignmentId).workspaceId();
    String cleanNote = note == null || note.isBlank() ? null : note.strip();
    if (cleanNote != null && !validText(cleanNote, 500))
      throw new AttemptException(AttemptError.QUESTION_FEEDBACK_INVALID, "/note");
    Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    boolean updated =
        feedback.dismiss(workspaceId, assignmentId, feedbackId, tenant.accountId(), now, cleanNote);
    QuestionFeedback report =
        feedback
            .findForAssignment(workspaceId, assignmentId, feedbackId)
            .orElseThrow(() -> new AttemptException(AttemptError.QUESTION_FEEDBACK_NOT_FOUND));
    if (!updated) throw new AttemptException(AttemptError.QUESTION_FEEDBACK_CLOSED);
    audit.record(
        new RecordAuditCommand(
            AuditSource.ACCESS_CONTROL,
            "ATTEMPT_QUESTION_FEEDBACK_DISMISSED",
            tenant.accountId(),
            workspaceId,
            "ASSESSMENT_ASSIGNMENT",
            assignmentId.toString(),
            null,
            null,
            Map.of(
                "feedbackId", feedbackId.toString(), "questionId", report.questionId().toString()),
            now));
    String name = accounts.accountDisplayNames(List.of(report.studentId())).get(report.studentId());
    return view(report, new Student(report.studentId(), name));
  }

  private static Category category(String value) {
    if (value != null) {
      for (Category category : Category.values()) {
        if (category.name().equals(value)) return category;
      }
    }
    throw new AttemptException(AttemptError.QUESTION_FEEDBACK_INVALID, "/category");
  }

  private static boolean validText(String value, int limit) {
    return value.indexOf(0) < 0 && value.codePointCount(0, value.length()) <= limit;
  }

  private static Feedback view(QuestionFeedback report, Student student) {
    return new Feedback(
        report.id(),
        report.attemptId(),
        report.questionId(),
        report.position(),
        student,
        report.category(),
        report.comment(),
        report.status(),
        report.createdAt(),
        report.closedAt(),
        student == null ? null : report.closeNote(),
        report.regradeId());
  }
}
