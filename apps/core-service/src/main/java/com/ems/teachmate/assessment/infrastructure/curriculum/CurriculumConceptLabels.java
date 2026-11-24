package com.ems.teachmate.assessment.infrastructure.curriculum;

import com.ems.teachmate.assessment.application.port.out.ConceptLabels;
import com.ems.teachmate.assessment.application.query.ConceptLabel;
import com.ems.teachmate.curriculum.application.port.in.ConceptReferenceUseCase;
import com.ems.teachmate.curriculum.application.query.ConceptReference;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class CurriculumConceptLabels implements ConceptLabels {
  private final ConceptReferenceUseCase references;

  public Map<UUID, ConceptLabel> visible(TenantContext tenant, Collection<UUID> conceptIds) {
    List<UUID> ids = conceptIds.stream().distinct().toList();
    Map<UUID, ConceptLabel> labels = new HashMap<>();
    try {
      for (int start = 0; start < ids.size(); start += 100)
        for (ConceptReference ref :
            references.labels(tenant, ids.subList(start, Math.min(start + 100, ids.size()))))
          labels.put(
              ref.conceptId(),
              new ConceptLabel(ref.name(), ref.subjectName(), ref.chapterName(), ref.lessonName()));
    } catch (CurriculumAccessDeniedException exception) {
      return Map.of();
    }
    return Map.copyOf(labels);
  }
}
