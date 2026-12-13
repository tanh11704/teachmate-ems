package com.ems.teachmate.curriculum.application.port.out;

import com.ems.teachmate.curriculum.application.query.ConceptReference;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ConceptReferenceStore {
  /**
   * Locks selectable workspace concepts FOR SHARE in ID order. Requires an open caller transaction
   * held until its mapping has been saved; does not lock subjects.
   */
  List<ConceptReference> lockSelectableInWorkspace(
      TenantContext tenant, Collection<UUID> conceptIds);

  /** Returns current workspace labels, including archived concepts, without acquiring locks. */
  List<ConceptReference> workspaceLabels(TenantContext tenant, Collection<UUID> conceptIds);

  /** Returns selectable published platform concepts without acquiring locks. */
  List<ConceptReference> selectablePlatform(Collection<UUID> conceptIds);

  /** Returns the last published platform labels, including unselectable concepts, without locks. */
  List<ConceptReference> platformLabels(Collection<UUID> conceptIds);

  /** Returns ACTIVE concepts in the latest platform release using only release snapshots. */
  List<ConceptReference> selectablePlatformRelease(Collection<UUID> conceptIds);

  /** Returns last published platform labels without consulting the platform draft. */
  List<ConceptReference> platformReleaseLabels(Collection<UUID> conceptIds);
}
