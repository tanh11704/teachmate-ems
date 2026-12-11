package com.ems.teachmate.questionbank.application.port.out;

import com.ems.teachmate.questionbank.application.port.out.ConceptSuggester.ConceptOption;
import com.ems.teachmate.questionbank.application.query.QuestionConceptLabel;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Curriculum concepts as seen by the question bank; the curriculum context owns them. */
public interface ConceptCatalog {
  /**
   * The given concepts the tenant may newly map. Must run in the transaction that saves the
   * mapping, so a concept cannot be archived between this check and the save.
   */
  Set<UUID> selectable(TenantContext tenant, Collection<UUID> conceptIds);

  /** Labels of already mapped concepts, including ones that can no longer be selected. */
  Map<UUID, QuestionConceptLabel> labels(TenantContext tenant, Collection<UUID> conceptIds);

  List<ConceptOption> subjectConcepts(TenantContext tenant, UUID subjectId, boolean platform);
}
