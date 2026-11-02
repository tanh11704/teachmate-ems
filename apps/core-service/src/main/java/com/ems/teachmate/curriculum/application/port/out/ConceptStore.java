package com.ems.teachmate.curriculum.application.port.out;

import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConceptStore {
  Concept create(TenantContext tenant, Concept concept);

  Concept save(TenantContext tenant, Concept concept);

  List<Concept> saveAll(TenantContext tenant, List<Concept> concepts);

  /** Rejects deleting a concept that is still referenced, e.g. mapped to questions. */
  void delete(TenantContext tenant, Concept concept);

  Optional<Concept> findById(TenantContext tenant, UUID conceptId);

  /** Locks the concept until the current application transaction ends. */
  Optional<Concept> findForUpdate(TenantContext tenant, UUID conceptId);

  /** Locks existing lesson concepts in stable ID order, returning them in display order. */
  List<Concept> findByLessonForUpdate(TenantContext tenant, UUID lessonId);

  /** Concepts of a lesson in display order. */
  List<Concept> findByLesson(TenantContext tenant, UUID lessonId);

  /** Every concept of the subject in display order within its lesson. */
  List<Concept> findBySubject(TenantContext tenant, UUID subjectId);
}
