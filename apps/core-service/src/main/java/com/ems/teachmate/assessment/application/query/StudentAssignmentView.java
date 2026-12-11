package com.ems.teachmate.assessment.application.query;

import com.ems.teachmate.assessment.domain.model.AssessmentType;
import com.ems.teachmate.assessment.domain.model.StudentAssignmentState;
import java.time.Instant;
import java.util.UUID;

public record StudentAssignmentView(
    UUID assignmentId,
    UUID classroomId,
    String classroomName,
    String subject,
    String title,
    AssessmentType assessmentType,
    Instant opensAt,
    Instant closesAt,
    int durationSeconds,
    int maxAttempts,
    int attemptsUsed,
    int attemptsRemaining,
    StudentAssignmentState status,
    boolean startable,
    boolean resumable) {}
