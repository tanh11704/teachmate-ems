package com.ems.teachmate.identity.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.identity.domain.model.EmailVerification;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.EmailVerificationEntity;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface EmailVerificationMapper {
  EmailVerification toDomain(EmailVerificationEntity entity);

  EmailVerificationEntity toEntity(EmailVerification verification);
}
