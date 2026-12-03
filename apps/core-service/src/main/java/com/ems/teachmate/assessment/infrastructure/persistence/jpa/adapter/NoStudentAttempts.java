package com.ems.teachmate.assessment.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.assessment.application.port.out.StudentAttempts;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Until TM-61 persists attempts, every student has used zero attempts. */
@Component
public class NoStudentAttempts implements StudentAttempts {
  @Override
  public Map<UUID, Integer> used(UUID studentId, Collection<UUID> assignmentIds) {
    return Map.of();
  }
}
