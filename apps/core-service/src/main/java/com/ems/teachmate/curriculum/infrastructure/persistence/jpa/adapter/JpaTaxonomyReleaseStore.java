package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.curriculum.application.port.out.TaxonomyReleaseStore;
import com.ems.teachmate.curriculum.domain.model.TaxonomyRelease;
import com.ems.teachmate.curriculum.domain.model.TaxonomyReleaseNode;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.mapper.TaxonomyReleaseMapper;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository.JpaTaxonomyReleaseRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaTaxonomyReleaseStore implements TaxonomyReleaseStore {
  private final JpaTaxonomyReleaseRepository repository;
  private final TaxonomyReleaseMapper mapper;

  @Override
  public Optional<TaxonomyRelease> findLatest() {
    return repository.findFirstByOrderByVersionDesc().map(mapper::toDomain);
  }

  @Override
  public List<TaxonomyReleaseNode> findNodes(UUID releaseId) {
    return repository.findNodes(releaseId).stream().map(mapper::toDomain).toList();
  }

  @Override
  public List<TaxonomyReleaseNode> findSubjects(UUID releaseId) {
    return repository.findSubjects(releaseId).stream().map(mapper::toDomain).toList();
  }

  @Override
  public List<TaxonomyReleaseNode> findSubjectNodes(UUID releaseId, UUID subjectId) {
    return repository.findSubjectNodes(releaseId, subjectId).stream()
        .map(mapper::toDomain)
        .toList();
  }
}
