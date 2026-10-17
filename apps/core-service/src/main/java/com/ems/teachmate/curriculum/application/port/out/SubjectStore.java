package com.ems.teachmate.curriculum.application.port.out;

import com.ems.teachmate.curriculum.domain.model.Subject;
import java.util.Optional;

public interface SubjectStore {
  Subject insertIfAbsent(Subject subject);

  Optional<Subject> findByCode(String code);
}
