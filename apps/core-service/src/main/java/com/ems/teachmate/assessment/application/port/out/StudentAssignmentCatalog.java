package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.assessment.application.port.out.StudentClassrooms.ClassroomKey;
import com.ems.teachmate.assessment.domain.model.AssessmentType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StudentAssignmentCatalog {
  enum Bucket {
    OPEN,
    UPCOMING,
    DONE
  }

  record Row(
      UUID assignmentId,
      UUID classroomId,
      String title,
      AssessmentType type,
      Instant opensAt,
      Instant closesAt,
      int durationSeconds,
      int maxAttempts) {}

  record Slice(List<Row> rows, long total) {}

  /** TM-61 must move attempt-exhausted assignments from OPEN to DONE before counting and paging. */
  Slice page(
      UUID studentId,
      Collection<ClassroomKey> classrooms,
      Bucket bucket,
      Instant now,
      int page,
      int size);

  Optional<Row> find(UUID studentId, UUID assignmentId, Collection<ClassroomKey> classrooms);
}
