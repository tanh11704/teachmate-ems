package com.ems.teachmate.curriculum.application.port.in;

import com.ems.teachmate.curriculum.application.query.ConceptReference;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Lets other contexts reference curriculum concepts by stable ID without reading its tables. */
public interface ConceptReferenceUseCase {
  /**
   * Concepts the tenant may newly map: own ACTIVE concepts of ACTIVE subjects, plus platform
   * concepts ACTIVE in the latest release. Unknown, foreign or unselectable IDs are omitted. Must
   * run inside the caller's transaction, which keeps workspace concepts share-locked until the
   * mapping is saved.
   */
  List<ConceptReference> selectable(TenantContext tenant, Collection<UUID> conceptIds);

  /** Labels of visible concepts, including ones no longer selectable; foreign IDs are omitted. */
  List<ConceptReference> labels(TenantContext tenant, Collection<UUID> conceptIds);
}
