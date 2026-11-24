package com.ems.teachmate.curriculum.application.service;

import com.ems.teachmate.curriculum.application.port.in.ConceptReferenceUseCase;
import com.ems.teachmate.curriculum.application.port.out.ConceptReferenceStore;
import com.ems.teachmate.curriculum.application.query.ConceptReference;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConceptReferenceService implements ConceptReferenceUseCase {
  static final int MAX_CONCEPT_IDS = 100;
  private final ConceptReferenceStore store;
  private final RbacStore rbac;

  public ConceptReferenceService(ConceptReferenceStore store, RbacStore rbac) {
    this.store = store;
    this.rbac = rbac;
  }

  @Override
  // MANDATORY: a share lock taken in its own transaction would be released before the caller saves.
  @Transactional(propagation = Propagation.MANDATORY)
  public List<ConceptReference> selectable(TenantContext tenant, Collection<UUID> conceptIds) {
    List<UUID> ids = requestedIds(tenant, conceptIds);
    if (ids.isEmpty()) return List.of();
    return inRequestOrder(
        ids, store.lockSelectableInWorkspace(tenant, ids), store.selectablePlatform(ids));
  }

  @Override
  // Read callers may deliberately redact labels when CONTENT_READ is absent. A denied lookup
  // must not mark their enclosing assessment transaction rollback-only.
  @Transactional(readOnly = true, noRollbackFor = CurriculumAccessDeniedException.class)
  public List<ConceptReference> labels(TenantContext tenant, Collection<UUID> conceptIds) {
    List<UUID> ids = requestedIds(tenant, conceptIds);
    if (ids.isEmpty()) return List.of();
    return inRequestOrder(ids, store.workspaceLabels(tenant, ids), store.platformLabels(ids));
  }

  /** Checked before any lookup so callers without permission cannot probe which IDs exist. */
  private List<UUID> requestedIds(TenantContext tenant, Collection<UUID> conceptIds) {
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_READ"))
      throw new CurriculumAccessDeniedException();
    List<UUID> ids = List.copyOf(new LinkedHashSet<UUID>(conceptIds));
    if (ids.size() > MAX_CONCEPT_IDS)
      throw new InvalidCurriculumDataException(
          CurriculumErrorCode.CONCEPT_REFERENCE_LIMIT, "/conceptIds");
    return ids;
  }

  private static List<ConceptReference> inRequestOrder(
      List<UUID> ids, List<ConceptReference> workspace, List<ConceptReference> platform) {
    Map<UUID, ConceptReference> found =
        Stream.concat(workspace.stream(), platform.stream())
            .collect(Collectors.toMap(ConceptReference::conceptId, Function.identity()));
    return ids.stream().filter(found::containsKey).map(found::get).toList();
  }
}
