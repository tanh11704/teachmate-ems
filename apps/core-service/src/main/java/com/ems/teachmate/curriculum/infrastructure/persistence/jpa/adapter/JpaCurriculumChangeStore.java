package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.curriculum.application.port.out.CurriculumChangeStore;
import com.ems.teachmate.curriculum.application.query.CurriculumChangePage;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.CurriculumChangeEntity;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.mapper.CurriculumChangeMapper;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository.JpaCurriculumChangeRepository;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaCurriculumChangeStore implements CurriculumChangeStore {
  private final JpaCurriculumChangeRepository repository;
  private final CurriculumChangeMapper mapper;

  @Override
  public void append(TenantContext tenant, List<CurriculumChange> changes) {
    if (changes.stream().anyMatch(change -> !tenant.tenantId().equals(change.workspaceId())))
      throw new CurriculumAccessDeniedException();
    repository.saveAllAndFlush(changes.stream().map(mapper::toEntity).toList());
  }

  @Override
  public CurriculumChangePage findBySubject(
      TenantContext tenant, UUID subjectId, int page, int size) {
    return toPage(
        repository.findByWorkspaceIdAndSubjectIdOrderByOccurredAtDescIdDesc(
            tenant.tenantId(), subjectId, PageRequest.of(page, size)));
  }

  @Override
  public CurriculumChangePage findByNode(TenantContext tenant, UUID nodeId, int page, int size) {
    return toPage(
        repository.findByWorkspaceIdAndNodeIdOrderByOccurredAtDescIdDesc(
            tenant.tenantId(), nodeId, PageRequest.of(page, size)));
  }

  private CurriculumChangePage toPage(Page<CurriculumChangeEntity> result) {
    return new CurriculumChangePage(
        result.getContent().stream().map(mapper::toDomain).toList(),
        result.getNumber(),
        result.getSize(),
        result.getTotalElements(),
        result.getTotalPages(),
        result.hasNext());
  }
}
