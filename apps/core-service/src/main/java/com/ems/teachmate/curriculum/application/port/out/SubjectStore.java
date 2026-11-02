package com.ems.teachmate.curriculum.application.port.out;

import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.SubjectStatus;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubjectStore {
  Subject create(TenantContext tenant, Subject subject);

  Subject save(TenantContext tenant, Subject subject);

  Optional<Subject> findById(TenantContext tenant, UUID subjectId);

  /** Locks the subject until the caller's write transaction completes. */
  Optional<Subject> findForUpdate(TenantContext tenant, UUID subjectId);

  /** Locks the subject of a chapter or lesson without loading the topic itself. */
  Optional<Subject> findForUpdateByTopic(TenantContext tenant, UUID topicId);

  /** Locks the subject of a concept without loading the concept itself. */
  Optional<Subject> findForUpdateByConcept(TenantContext tenant, UUID conceptId);

  /** Null filters are ignored; {@code query} matches part of the name, case-insensitively. */
  List<Subject> findAll(
      TenantContext tenant, String query, String gradeLevel, SubjectStatus status);
}
