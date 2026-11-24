package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.application.port.in.ClassroomUsageQuery;
import com.ems.teachmate.classroom.application.port.out.ClassroomStore;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ClassroomUsageService implements ClassroomUsageQuery {
  private final ClassroomStore classrooms;

  public long countActive(UUID workspaceId) {
    return classrooms.countActive(workspaceId);
  }
}
