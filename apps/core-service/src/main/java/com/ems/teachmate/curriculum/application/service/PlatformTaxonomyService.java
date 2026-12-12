package com.ems.teachmate.curriculum.application.service;

import com.ems.teachmate.curriculum.application.port.in.PlatformTaxonomyUseCase;
import com.ems.teachmate.curriculum.application.port.out.TaxonomyReleaseStore;
import com.ems.teachmate.curriculum.application.query.PlatformTaxonomyTreeView;
import com.ems.teachmate.curriculum.application.query.PlatformTaxonomyTreeView.Chapter;
import com.ems.teachmate.curriculum.application.query.PlatformTaxonomyTreeView.Concept;
import com.ems.teachmate.curriculum.application.query.PlatformTaxonomyTreeView.ConceptLink;
import com.ems.teachmate.curriculum.application.query.PlatformTaxonomyTreeView.Lesson;
import com.ems.teachmate.curriculum.application.query.PlatformTaxonomyTreeView.Summary;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.model.CurriculumNodeType;
import com.ems.teachmate.curriculum.domain.model.TaxonomyNodeStatus;
import com.ems.teachmate.curriculum.domain.model.TaxonomyPrerequisite;
import com.ems.teachmate.curriculum.domain.model.TaxonomyRelease;
import com.ems.teachmate.curriculum.domain.model.TaxonomyReleaseNode;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PlatformTaxonomyService implements PlatformTaxonomyUseCase {
  private final TaxonomyReleaseStore releases;
  private final RbacStore rbac;

  private void requireRead(TenantContext tenant) {
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_READ"))
      throw new CurriculumAccessDeniedException();
  }

  @Override
  public List<Summary> subjects(TenantContext tenant) {
    requireRead(tenant);
    TaxonomyRelease release = releases.findLatest().orElse(null);
    return release == null
        ? List.of()
        : releases.findSubjects(release.id()).stream()
            .map(node -> subject(node, release.version()))
            .toList();
  }

  @Override
  public PlatformTaxonomyTreeView tree(TenantContext tenant, UUID subjectId) {
    requireRead(tenant);
    TaxonomyRelease release = releases.findLatest().orElseThrow(CurriculumNotFoundException::new);
    List<TaxonomyReleaseNode> nodes = releases.findSubjectNodes(release.id(), subjectId);
    TaxonomyReleaseNode subject =
        nodes.stream()
            .filter(node -> node.nodeType() == CurriculumNodeType.SUBJECT)
            .findFirst()
            .orElseThrow(CurriculumNotFoundException::new);
    Map<UUID, ConceptLink> visibleConcepts = new HashMap<>();
    for (TaxonomyReleaseNode node : nodes) {
      if (node.nodeType() == CurriculumNodeType.CONCEPT
          && node.status() == TaxonomyNodeStatus.ACTIVE)
        visibleConcepts.put(node.nodeId(), new ConceptLink(node.nodeId(), node.name()));
    }
    Map<UUID, List<ConceptLink>> prerequisites = new HashMap<>();
    Map<UUID, List<ConceptLink>> dependents = new HashMap<>();
    for (TaxonomyPrerequisite edge : releases.findSubjectPrerequisites(release.id(), subjectId)) {
      ConceptLink prerequisite = visibleConcepts.get(edge.prerequisiteId());
      ConceptLink dependent = visibleConcepts.get(edge.conceptId());
      if (prerequisite != null && dependent != null) {
        children(prerequisites, dependent.id()).add(prerequisite);
        children(dependents, prerequisite.id()).add(dependent);
      }
    }
    Map<UUID, List<Lesson>> lessons = new HashMap<>();
    Map<UUID, List<Concept>> concepts = new HashMap<>();
    List<Chapter> chapters = new ArrayList<>();
    for (TaxonomyReleaseNode node : nodes) {
      UUID id = node.nodeId();
      String name = node.name();
      int order = node.sortOrder();
      switch (node.nodeType()) {
        case SUBJECT -> {}
        case CHAPTER -> chapters.add(new Chapter(id, name, order, children(lessons, id)));
        case LESSON ->
            children(lessons, node.parentId())
                .add(new Lesson(id, name, order, children(concepts, id)));
        case CONCEPT -> {
          if (visibleConcepts.containsKey(id))
            children(concepts, node.parentId())
                .add(
                    new Concept(
                        id,
                        name,
                        node.description(),
                        order,
                        sortedLinks(prerequisites, id),
                        sortedLinks(dependents, id)));
        }
      }
    }
    return new PlatformTaxonomyTreeView(
        release.version(), subject(subject, release.version()), chapters);
  }

  private static List<ConceptLink> sortedLinks(Map<UUID, List<ConceptLink>> links, UUID id) {
    return links.getOrDefault(id, List.of()).stream()
        .sorted(
            Comparator.comparing(ConceptLink::name, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(ConceptLink::id))
        .toList();
  }

  private static <T> List<T> children(Map<UUID, List<T>> children, UUID parent) {
    return children.computeIfAbsent(parent, key -> new ArrayList<>());
  }

  private static Summary subject(TaxonomyReleaseNode node, int version) {
    return new Summary(node.nodeId(), node.name(), node.gradeLevel(), node.framework(), version);
  }
}
