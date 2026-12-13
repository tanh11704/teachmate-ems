package com.ems.teachmate.attempt.application.port.in;

import com.ems.teachmate.attempt.application.port.in.AssignmentResults.Student;
import com.ems.teachmate.attempt.domain.model.QuestionFeedback.Category;
import com.ems.teachmate.attempt.domain.model.QuestionFeedback.Status;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface QuestionFeedbacks {
  Submission submit(
      TenantContext tenant, UUID attemptId, UUID questionId, String category, String comment);

  Listing listOwn(TenantContext tenant, UUID attemptId);

  Listing listForAssignment(TenantContext tenant, UUID assessmentId, UUID assignmentId);

  Feedback dismiss(
      TenantContext tenant, UUID assessmentId, UUID assignmentId, UUID feedbackId, String note);

  record Submission(Feedback feedback, boolean created) {}

  record Listing(List<Feedback> feedback) {}

  record Feedback(
      UUID feedbackId,
      UUID attemptId,
      UUID questionId,
      int position,
      Student student,
      Category category,
      String comment,
      Status status,
      Instant createdAt,
      Instant closedAt,
      String closeNote,
      UUID regradeId) {}
}
