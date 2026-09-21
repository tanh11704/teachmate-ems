package com.ems.teachmate.identity.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.AccountEntity;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface AccountMapper {
  Account toDomain(AccountEntity entity);

  AccountEntity toEntity(Account account);
}
