package com.ems.teachmate.media.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.media.domain.model.MediaAsset;
import com.ems.teachmate.media.infrastructure.persistence.jpa.entity.MediaAssetEntity;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface MediaAssetMapper {
  MediaAsset toDomain(MediaAssetEntity entity);

  MediaAssetEntity toEntity(MediaAsset asset);
}
