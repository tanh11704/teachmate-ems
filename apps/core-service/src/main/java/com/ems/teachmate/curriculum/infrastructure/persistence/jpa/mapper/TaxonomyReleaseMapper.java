package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.curriculum.domain.model.TaxonomyRelease;
import com.ems.teachmate.curriculum.domain.model.TaxonomyReleaseNode;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.TaxonomyReleaseEntity;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository.JpaTaxonomyReleaseRepository.NodeSnapshot;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface TaxonomyReleaseMapper {
  TaxonomyRelease toDomain(TaxonomyReleaseEntity entity);

  TaxonomyReleaseNode toDomain(NodeSnapshot snapshot);
}
