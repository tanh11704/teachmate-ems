package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.curriculum.application.port.out.CurriculumStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumException;
import com.ems.teachmate.curriculum.domain.model.Curriculum;
import com.ems.teachmate.curriculum.domain.model.CurriculumItem;
import com.ems.teachmate.curriculum.domain.model.CurriculumItemType;
import com.ems.teachmate.curriculum.domain.model.CurriculumOwnership;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.mapper.CurriculumMapper;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository.JpaCurriculumItemRepository;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository.JpaCurriculumRepository;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository.JpaSubjectRepository;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
class JpaCurriculumStore implements CurriculumStore, SubjectStore {
  private final JpaSubjectRepository subjects;
  private final JpaCurriculumRepository curricula;
  private final JpaCurriculumItemRepository items;
  private final CurriculumMapper mapper;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Subject insertIfAbsent(Subject subject) {
    subjects.insertIfAbsent(mapper.toEntity(subject));
    Subject stored = findByCode(subject.code()).orElseThrow();
    if (!stored.name().equals(subject.name())) {
      throw new InvalidCurriculumException("Mã môn học đã tồn tại với tên khác.");
    }
    return stored;
  }

  @Override
  public Optional<Subject> findByCode(String code) {
    return subjects.findByCode(code).map(mapper::toDomain);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Curriculum insertPlatform(Curriculum curriculum) {
    if (curriculum.ownership() != CurriculumOwnership.PLATFORM) {
      throw new CurriculumAccessDeniedException();
    }
    return insert(curriculum);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Curriculum insertTeacher(TenantContext tenant, Curriculum curriculum) {
    if (curriculum.ownership() != CurriculumOwnership.TEACHER
        || !tenant.tenantId().equals(curriculum.workspaceId())
        || !tenant.accountId().equals(curriculum.ownerAccountId())) {
      throw new CurriculumAccessDeniedException();
    }
    return insert(curriculum);
  }

  @Override
  public Optional<Curriculum> findPlatformById(UUID id) {
    return curricula.findByIdAndOwnership(id, CurriculumOwnership.PLATFORM).map(mapper::toDomain);
  }

  @Override
  public Optional<Curriculum> findTeacherById(TenantContext tenant, UUID id) {
    return curricula
        .findByIdAndOwnershipAndWorkspaceIdAndOwnerAccountId(
            id, CurriculumOwnership.TEACHER, tenant.tenantId(), tenant.accountId())
        .map(mapper::toDomain);
  }

  private Curriculum insert(Curriculum curriculum) {
    validateSources(curriculum);
    if (curricula.insertIfAbsent(mapper.toEntity(curriculum)) == 1) {
      // Flush chapters before lessons to satisfy the immediate parent FK.
      for (CurriculumItemType type : CurriculumItemType.values()) {
        items.saveAllAndFlush(
            curriculum.items().stream()
                .filter(item -> item.type() == type)
                .map(mapper::toEntity)
                .toList());
      }
    }
    Curriculum stored =
        curricula
            .findByCodeAndVersionAndOwnershipAndWorkspaceIdAndOwnerAccountId(
                curriculum.code(),
                curriculum.version(),
                curriculum.ownership(),
                curriculum.workspaceId(),
                curriculum.ownerAccountId())
            .map(mapper::toDomain)
            .orElseThrow();
    stored.verifyReplay(curriculum);
    return stored;
  }

  private void validateSources(Curriculum curriculum) {
    if (curriculum.sourceCurriculumId() != null
        && curricula.countAccessibleSource(
                curriculum.sourceCurriculumId(),
                CurriculumOwnership.PLATFORM,
                curriculum.workspaceId(),
                curriculum.ownerAccountId())
            == 0) {
      throw new CurriculumAccessDeniedException();
    }
    Set<UUID> sources =
        curriculum.items().stream()
            .map(CurriculumItem::sourceItemId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    if (!sources.isEmpty()
        && (curriculum.sourceCurriculumId() == null
            || items.countByCurriculumIdAndIdIn(curriculum.sourceCurriculumId(), sources)
                != sources.size())) {
      throw new CurriculumAccessDeniedException();
    }
  }
}
