package com.ems.teachmate.identity.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.identity.application.port.out.AccessControlChangeStore;
import com.ems.teachmate.identity.application.query.AccessControlChangeCursor;
import com.ems.teachmate.identity.application.query.AccessControlChangePage;
import com.ems.teachmate.identity.application.query.AccessControlChangeQuery;
import com.ems.teachmate.identity.domain.model.AccessControlChange;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.AccessControlChangeEntity;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.mapper.AccessControlChangeMapper;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.repository.JpaAccessControlChangeRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaAccessControlChangeStore implements AccessControlChangeStore {
  private final JpaAccessControlChangeRepository repository;
  private final AccessControlChangeMapper mapper;

  public AccessControlChange append(AccessControlChange change) {
    return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(change)));
  }

  public AccessControlChangePage find(AccessControlChangeQuery query) {
    AccessControlChangeCursor cursor = query.cursor();
    List<AccessControlChangeEntity> rows =
        repository.findPage(
            query.targetAccountId(),
            query.roleCode(),
            cursor == null ? null : cursor.changedAt(),
            cursor == null ? null : cursor.id(),
            PageRequest.of(0, query.limit() + 1));
    List<AccessControlChange> items =
        rows.stream().limit(query.limit()).map(mapper::toDomain).toList();
    AccessControlChange last = items.isEmpty() ? null : items.getLast();
    return new AccessControlChangePage(
        items,
        rows.size() > query.limit()
            ? new AccessControlChangeCursor(last.changedAt(), last.id())
            : null);
  }
}
