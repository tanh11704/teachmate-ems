package com.ems.teachmate.questionbank.infrastructure.curriculum;

import com.ems.teachmate.curriculum.application.port.in.ConceptReferenceUseCase;
import com.ems.teachmate.curriculum.application.query.ConceptReference;
import com.ems.teachmate.curriculum.application.query.ConceptReferenceSource;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.questionbank.application.port.out.ConceptCatalog;
import com.ems.teachmate.questionbank.application.query.QuestionConceptLabel;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
class CurriculumConceptCatalog implements ConceptCatalog {
  // ConceptReferenceUseCase rejects larger lookups; a page of questions can map more concepts.
  private static final int LOOKUP_SIZE = 100;
  private final ConceptReferenceUseCase references;

  CurriculumConceptCatalog(ConceptReferenceUseCase references) {
    this.references = references;
  }

  @Override
  public Set<UUID> selectable(TenantContext tenant, Collection<UUID> conceptIds) {
    try {
      return references.selectable(tenant, conceptIds).stream()
          .map(ConceptReference::conceptId)
          .collect(Collectors.toSet());
    } catch (CurriculumAccessDeniedException exception) {
      throw new QuestionAccessDeniedException();
    }
  }

  @Override
  public Map<UUID, QuestionConceptLabel> labels(TenantContext tenant, Collection<UUID> conceptIds) {
    List<UUID> ids = conceptIds.stream().distinct().toList();
    Map<UUID, QuestionConceptLabel> labels = new HashMap<UUID, QuestionConceptLabel>();
    try {
      for (int start = 0; start < ids.size(); start += LOOKUP_SIZE) {
        List<UUID> chunk = ids.subList(start, Math.min(start + LOOKUP_SIZE, ids.size()));
        for (ConceptReference reference : references.labels(tenant, chunk))
          labels.put(
              reference.conceptId(),
              new QuestionConceptLabel(
                  reference.name(),
                  reference.subjectName(),
                  reference.chapterName(),
                  reference.lessonName(),
                  reference.source() == ConceptReferenceSource.PLATFORM,
                  reference.selectable()));
      }
    } catch (CurriculumAccessDeniedException exception) {
      throw new QuestionAccessDeniedException();
    }
    return labels;
  }
}
