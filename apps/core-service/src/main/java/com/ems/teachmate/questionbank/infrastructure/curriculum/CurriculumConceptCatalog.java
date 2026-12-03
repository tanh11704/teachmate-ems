package com.ems.teachmate.questionbank.infrastructure.curriculum;

import com.ems.teachmate.curriculum.application.port.in.ConceptReferenceUseCase;
import com.ems.teachmate.curriculum.application.port.in.PlatformTaxonomyUseCase;
import com.ems.teachmate.curriculum.application.port.in.SubjectTreeUseCase;
import com.ems.teachmate.curriculum.application.query.ConceptReference;
import com.ems.teachmate.curriculum.application.query.ConceptReferenceSource;
import com.ems.teachmate.curriculum.application.query.PlatformTaxonomyTreeView;
import com.ems.teachmate.curriculum.application.query.SubjectTreeView;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.model.ConceptStatus;
import com.ems.teachmate.curriculum.domain.model.SubjectStatus;
import com.ems.teachmate.questionbank.application.port.out.ConceptCatalog;
import com.ems.teachmate.questionbank.application.port.out.ConceptSuggester.ConceptOption;
import com.ems.teachmate.questionbank.application.query.QuestionConceptLabel;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.questionbank.domain.exception.QuestionImportException;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.ArrayList;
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
  private final SubjectTreeUseCase workspaceTrees;
  private final PlatformTaxonomyUseCase platformTrees;

  CurriculumConceptCatalog(
      ConceptReferenceUseCase references,
      SubjectTreeUseCase workspaceTrees,
      PlatformTaxonomyUseCase platformTrees) {
    this.references = references;
    this.workspaceTrees = workspaceTrees;
    this.platformTrees = platformTrees;
  }

  @Override
  public List<ConceptOption> subjectConcepts(
      TenantContext tenant, UUID subjectId, boolean platform) {
    List<ConceptOption> options = new ArrayList<>();
    try {
      if (platform) {
        PlatformTaxonomyTreeView tree = platformTrees.tree(tenant, subjectId);
        for (PlatformTaxonomyTreeView.Chapter chapter : tree.chapters()) {
          for (PlatformTaxonomyTreeView.Lesson lesson : chapter.lessons()) {
            for (PlatformTaxonomyTreeView.Concept concept : lesson.concepts()) {
              options.add(
                  new ConceptOption(
                      concept.id(), concept.name(), chapter.name(), lesson.name(), true));
            }
          }
        }
      } else {
        SubjectTreeView tree = workspaceTrees.tree(tenant, subjectId);
        if (!SubjectStatus.ACTIVE.name().equals(tree.subject().status()))
          throw new CurriculumNotFoundException();
        for (SubjectTreeView.Chapter chapter : tree.chapters()) {
          for (SubjectTreeView.Lesson lesson : chapter.lessons()) {
            lesson.concepts().stream()
                .filter(concept -> ConceptStatus.ACTIVE.name().equals(concept.status()))
                .map(
                    concept ->
                        new ConceptOption(
                            concept.id(), concept.name(), chapter.name(), lesson.name(), false))
                .forEach(options::add);
          }
        }
      }
      return List.copyOf(options);
    } catch (CurriculumAccessDeniedException exception) {
      throw new QuestionAccessDeniedException();
    } catch (CurriculumNotFoundException exception) {
      throw new QuestionImportException(
          "QUESTION_IMPORT_SUBJECT_UNAVAILABLE", "Môn học không tồn tại hoặc chưa được phát hành.");
    }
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
