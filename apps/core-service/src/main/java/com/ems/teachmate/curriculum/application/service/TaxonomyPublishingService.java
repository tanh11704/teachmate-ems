package com.ems.teachmate.curriculum.application.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ems.teachmate.curriculum.application.port.in.TaxonomyPublishingUseCase;
import com.ems.teachmate.curriculum.application.port.out.ConceptStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.port.out.TaxonomyReleaseStore;
import com.ems.teachmate.curriculum.application.port.out.TopicStore;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.CurriculumNodeType;
import com.ems.teachmate.curriculum.domain.model.PlatformWorkspace;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.SubjectStatus;
import com.ems.teachmate.curriculum.domain.model.TaxonomyDiff;
import com.ems.teachmate.curriculum.domain.model.TaxonomyNodeStatus;
import com.ems.teachmate.curriculum.domain.model.TaxonomyRelease;
import com.ems.teachmate.curriculum.domain.model.TaxonomyReleaseNode;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TaxonomyPublishingService implements TaxonomyPublishingUseCase {
  private final RbacStore rbac;
  private final TaxonomyReleaseStore releases;
  private final SubjectStore subjects;
  private final TopicStore topics;
  private final ConceptStore concepts;

  public boolean isPublisher(TenantContext tenant) {
    return PlatformWorkspace.ID.equals(tenant.tenantId())
        && rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_PUBLISH");
  }

  public void requirePublisher(TenantContext tenant) {
    if (!isPublisher(tenant))
      throw new CurriculumAccessDeniedException();
  }

  @Override
  public DraftChanges changes(TenantContext tenant) {
    requirePublisher(tenant);
    TaxonomyRelease latest = releases.findLatest().orElse(null);
    List<TaxonomyReleaseNode> published = latest == null ? List.of() : releases.findNodes(latest.id());
    // Draft identity is only structural; it is never persisted or compared by the
    // diff.
    UUID snapshotId = latest == null ? PlatformWorkspace.ID : latest.id();
    return new DraftChanges(
        latest == null ? 0 : latest.version(),
        TaxonomyDiff.compare(published, draftNodes(tenant, snapshotId)));
  }

  private List<TaxonomyReleaseNode> draftNodes(TenantContext tenant, UUID snapshotId) {
    List<TaxonomyReleaseNode> nodes = new ArrayList<>();
    for (Subject subject : subjects.findAll(tenant, null, null, SubjectStatus.ACTIVE)) {
      nodes.add(
          new TaxonomyReleaseNode(
              snapshotId,
              subject.id(),
              CurriculumNodeType.SUBJECT,
              subject.id(),
              null,
              subject.name(),
              null,
              subject.gradeLevel(),
              subject.framework(),
              TaxonomyNodeStatus.ACTIVE,
              0));
      for (Topic topic : topics.findBySubject(tenant, subject.id())) {
        nodes.add(
            new TaxonomyReleaseNode(
                snapshotId,
                topic.id(),
                CurriculumNodeType.valueOf(topic.kind().name()),
                subject.id(),
                topic.parentId(),
                topic.name(),
                null,
                null,
                null,
                TaxonomyNodeStatus.ACTIVE,
                topic.sortOrder()));
      }
      for (Concept concept : concepts.findBySubject(tenant, subject.id())) {
        nodes.add(
            new TaxonomyReleaseNode(
                snapshotId,
                concept.id(),
                CurriculumNodeType.CONCEPT,
                subject.id(),
                concept.topicId(),
                concept.name(),
                concept.description(),
                null,
                null,
                TaxonomyNodeStatus.valueOf(concept.status().name()),
                concept.sortOrder()));
      }
    }
    return nodes;
  }
}
