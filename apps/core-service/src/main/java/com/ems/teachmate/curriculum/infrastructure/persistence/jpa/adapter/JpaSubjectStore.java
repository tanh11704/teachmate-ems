package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.SubjectStatus;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.SubjectEntity;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.mapper.SubjectMapper;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository.JpaSubjectRepository;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaSubjectStore implements SubjectStore {
  private static final String UNIQUE_NAME = "uq_subjects_workspace_name_grade_framework";
  private final JpaSubjectRepository repository;
  private final SubjectMapper mapper;

  @Override
  public Subject create(TenantContext tenant, Subject subject) {
    return write(tenant, subject);
  }

  @Override
  public Subject save(TenantContext tenant, Subject subject) {
    return write(tenant, subject);
  }

  @Override
  public Optional<Subject> findById(TenantContext tenant, UUID subjectId) {
    return repository.findByIdAndWorkspaceId(subjectId, tenant.tenantId()).map(mapper::toDomain);
  }

  @Override
  public List<Subject> findAll(
      TenantContext tenant, String query, String gradeLevel, SubjectStatus status) {
    Specification<SubjectEntity> specification =
        (root, ignored, builder) -> builder.equal(root.get("workspaceId"), tenant.tenantId());
    if (query != null && !query.isBlank()) {
      String pattern = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
      specification =
          specification.and(
              (root, ignored, builder) -> builder.like(builder.lower(root.get("name")), pattern));
    }
    if (gradeLevel != null && !gradeLevel.isBlank()) {
      String grade = gradeLevel.trim().toLowerCase(Locale.ROOT);
      specification =
          specification.and(
              (root, ignored, builder) ->
                  builder.equal(builder.lower(root.get("gradeLevel")), grade));
    }
    if (status != null) {
      specification =
          specification.and((root, ignored, builder) -> builder.equal(root.get("status"), status));
    }
    return repository
        .findAll(specification, Sort.by(Sort.Order.asc("name"), Sort.Order.asc("id")))
        .stream()
        .map(mapper::toDomain)
        .toList();
  }

  private Subject write(TenantContext tenant, Subject subject) {
    if (!tenant.tenantId().equals(subject.workspaceId()))
      throw new CurriculumAccessDeniedException();
    try {
      return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(subject)));
    } catch (DataIntegrityViolationException exception) {
      if (UNIQUE_NAME.equals(constraintName(exception)))
        throw new InvalidCurriculumDataException(CurriculumErrorCode.NAME_DUPLICATE, "/name");
      throw exception;
    }
  }

  private static String constraintName(DataIntegrityViolationException exception) {
    return exception.getCause() instanceof ConstraintViolationException violation
        ? violation.getConstraintName()
        : null;
  }
}
