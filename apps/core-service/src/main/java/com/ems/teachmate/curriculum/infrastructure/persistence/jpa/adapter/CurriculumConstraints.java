package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.adapter;

import java.util.Set;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

/** Lets adapters map known constraint violations to domain errors and rethrow the rest. */
final class CurriculumConstraints {
  private CurriculumConstraints() {}

  static boolean violates(DataIntegrityViolationException exception, Set<String> names) {
    return exception.getCause() instanceof ConstraintViolationException violation
        && violation.getConstraintName() != null
        && names.contains(violation.getConstraintName());
  }

  static boolean violatesForeignKey(DataIntegrityViolationException exception) {
    return exception.getCause() instanceof ConstraintViolationException violation
        && violation.getKind() == ConstraintViolationException.ConstraintKind.FOREIGN_KEY;
  }
}
