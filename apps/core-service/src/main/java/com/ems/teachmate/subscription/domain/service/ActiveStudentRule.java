package com.ems.teachmate.subscription.domain.service;

import com.ems.teachmate.subscription.domain.model.StudentEnrollmentSpan;
import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

public final class ActiveStudentRule {
  public static final int VERSION = 1;

  private ActiveStudentRule() {}

  public static Set<UUID> countedStudents(
      Instant from, Instant to, Collection<StudentEnrollmentSpan> spans) {
    return spans.stream()
        .filter(span -> !span.isExempt() && span.overlaps(from, to))
        .map(StudentEnrollmentSpan::studentId)
        .collect(Collectors.toUnmodifiableSet());
  }
}
