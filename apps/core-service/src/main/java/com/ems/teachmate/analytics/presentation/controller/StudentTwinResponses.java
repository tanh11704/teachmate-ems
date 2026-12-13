package com.ems.teachmate.analytics.presentation.controller;

import com.ems.teachmate.analytics.application.port.in.StudentTwinQuery.Concept;
import com.ems.teachmate.analytics.application.port.in.StudentTwinQuery.Policy;
import com.ems.teachmate.analytics.application.port.in.StudentTwinQuery.Student;
import com.ems.teachmate.analytics.application.port.in.StudentTwinQuery.StudentTwinView;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

final class StudentTwinResponses {
  private StudentTwinResponses() {}

  @JsonInclude(JsonInclude.Include.ALWAYS)
  record StudentTwin(
      Student student,
      UUID classroomId,
      UUID enrollmentId,
      Policy policy,
      Instant asOf,
      List<Concept> concepts) {
    static StudentTwin from(StudentTwinView view) {
      return new StudentTwin(
          view.student(),
          view.classroomId(),
          view.enrollmentId(),
          view.policy(),
          view.asOf(),
          view.concepts());
    }
  }
}
