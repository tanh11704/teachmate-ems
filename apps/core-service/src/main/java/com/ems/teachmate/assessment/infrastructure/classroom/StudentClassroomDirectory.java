package com.ems.teachmate.assessment.infrastructure.classroom;

import com.ems.teachmate.assessment.application.port.out.StudentClassrooms;
import com.ems.teachmate.classroom.application.port.in.StudentEnrollmentUseCase;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class StudentClassroomDirectory implements StudentClassrooms {
  private final StudentEnrollmentUseCase enrollments;

  @Override
  public List<CurrentClassroom> current(UUID studentId) {
    return enrollments.currentClassrooms(studentId).stream()
        .map(c -> new CurrentClassroom(c.workspaceId(), c.classroomId(), c.name(), c.subject()))
        .toList();
  }
}
