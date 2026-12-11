package com.ems.teachmate.curriculum.application.service;

import static com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode.CONCEPT_SEARCH_INVALID;

import com.ems.teachmate.curriculum.application.port.in.ConceptSearchUseCase;
import com.ems.teachmate.curriculum.application.port.out.ConceptSearchStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.query.ConceptSearchResult;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConceptSearchService implements ConceptSearchUseCase {
  static final int DEFAULT_LIMIT = 20;
  static final int MAX_LIMIT = 50;
  private static final int MAX_QUERY_LENGTH = 160;

  private final ConceptSearchStore store;
  private final SubjectStore subjects;
  private final RbacStore rbac;

  public ConceptSearchService(ConceptSearchStore store, SubjectStore subjects, RbacStore rbac) {
    this.store = store;
    this.subjects = subjects;
    this.rbac = rbac;
  }

  @Override
  @Transactional(readOnly = true)
  public List<ConceptSearchResult> search(
      TenantContext tenant, UUID subjectId, String query, Integer limit) {
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_READ")) {
      throw new CurriculumAccessDeniedException();
    }
    if (subjectId == null) {
      throw new InvalidCurriculumDataException(CONCEPT_SEARCH_INVALID, "/subjectId");
    }
    String trimmedQuery = query == null ? "" : query.strip();
    if (trimmedQuery.isEmpty()
        || trimmedQuery.codePointCount(0, trimmedQuery.length()) > MAX_QUERY_LENGTH) {
      throw new InvalidCurriculumDataException(CONCEPT_SEARCH_INVALID, "/q");
    }
    int resultLimit = limit == null ? DEFAULT_LIMIT : limit;
    if (resultLimit < 1 || resultLimit > MAX_LIMIT) {
      throw new InvalidCurriculumDataException(CONCEPT_SEARCH_INVALID, "/limit");
    }

    subjects.findById(tenant, subjectId).orElseThrow(CurriculumNotFoundException::new);
    return store.search(tenant, subjectId, trimmedQuery, resultLimit);
  }
}
